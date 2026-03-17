package com.bytesquire.testsquire.generator;

import com.bytesquire.testsquire.logging.TraceLogger;
import com.bytesquire.testsquire.testing.TestCase;
import com.bytesquire.testsquire.testing.suite.ApiTestSuite;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.LauncherDiscoveryRequest;
import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public class Main {

    private static final String CONFIG_FILE = "testsquire.properties";

    public static void main(String[] args) throws Exception {

        String mode = System.getProperty("mode", "generate");

        Properties config = loadConfig();

        switch (mode.toLowerCase()) {
            case "generate" -> { generate(config); TraceLogger.close(); }
            case "run"      -> { run();             TraceLogger.close(); }
            case "all"      -> { generate(config); run(); TraceLogger.close(); }
            default -> {
                System.err.println("Unknown mode: " + mode);
                System.err.println("Valid modes: generate, run, all");
                System.exit(1);
            }
        }
    }

    // -------------------------------------------------------------------------
    // CONFIG
    // -------------------------------------------------------------------------

    private static Properties loadConfig() throws IOException {

        Path configPath = Path.of(CONFIG_FILE).toAbsolutePath();
        System.out.println("📁 Config file: " + configPath);

        Properties config = new Properties();

        if (Files.exists(configPath)) {
            System.out.println("✅ Loading config from current working directory");
            try (InputStream in = Files.newInputStream(configPath)) {
                config.load(in);
            }
        } else {
            System.out.println("⚠️  " + CONFIG_FILE + " not found in current working directory — using defaults");
        }

        return config;
    }

    // -------------------------------------------------------------------------
    // GENERATE MODE
    // -------------------------------------------------------------------------

    private static void generate(Properties config) throws Exception {

        String swaggerUrl  = config.getProperty("swagger.url",    "http://localhost:8080/v3/api-docs");
        String swaggerFile = config.getProperty("swagger.output", "src/test/resources/swagger/swagger.json");
        String suiteOutput = config.getProperty("suite.output",   "src/test/resources/testcases/all-api-tests.json");

        String suiteName   = config.getProperty("suite.name",        "API Tests");
        String suiteEpic   = config.getProperty("suite.epic",        "API");
        String suiteFeature= config.getProperty("suite.feature",     "API Management");
        String suiteDesc   = config.getProperty("suite.description", "Auto-generated API test suite");

        System.out.println("\n▶  MODE: generate");
        System.out.println("   Swagger URL  : " + swaggerUrl);
        System.out.println("   Swagger file : " + swaggerFile);
        System.out.println("   Suite output : " + suiteOutput);

        // Ensure output directories exist
        Files.createDirectories(Path.of(swaggerFile).getParent());
        Files.createDirectories(Path.of(suiteOutput).getParent());

        // Step 1: Download swagger (skip if swagger.skip-download=true)
        boolean skipDownload = Boolean.parseBoolean(config.getProperty("swagger.skip-download", "false"));
        if (skipDownload && Files.exists(Path.of(swaggerFile))) {
            System.out.println("\n⏭  Skipping swagger download (swagger.skip-download=true) — using existing file");
        } else {
            System.out.println("\n⬇  Downloading swagger spec...");
            SwaggerFetcher.download(swaggerUrl, swaggerFile);
        }

        // Step 2: Parse & generate test cases
        System.out.println("\n⚙  Generating test cases...");
        OpenApiParser parser = new OpenApiParser(new FileInputStream(swaggerFile));
        List<TestCase> testCases = parser.generateTestCases();

        // Step 2.5: Prepend role setup TCs (register + login per configured role)
        List<TestCase> setupTcs = RoleSetupGenerator.generate(config);
        if (!setupTcs.isEmpty()) {
            System.out.println("\n🔐 Role setup: " + setupTcs.size() + " setup test cases generated");
            setupTcs.forEach(tc -> System.out.println(
                    "   " + tc.getId() + " [" + tc.getMethod() + " " + tc.getEndpoint() + "]"));
        }

        // Step 2.6: Load manually-authored data setup TCs from setup.testcases.file (optional)
        List<TestCase> dataSetupTcs = loadDataSetupTestCases(config);
        if (!dataSetupTcs.isEmpty()) {
            System.out.println("\n📋 Data setup: " + dataSetupTcs.size() + " setup test cases loaded from setup.testcases.file");
            dataSetupTcs.forEach(tc -> System.out.println(
                    "   " + tc.getId() + " [" + tc.getMethod() + " " + tc.getEndpoint() + "]"));
        }

        // Merge order: [roleSetup] + [dataSetup] + [swaggerTCs]
        if (!setupTcs.isEmpty() || !dataSetupTcs.isEmpty()) {
            List<TestCase> allTcs = new ArrayList<>();
            allTcs.addAll(setupTcs);
            allTcs.addAll(dataSetupTcs);
            allTcs.addAll(testCases);
            testCases = allTcs;
        }

        // Step 3: Resolve dependencies & sort
        DependencyPlanner.resolve(testCases);
        System.out.println("\n🔀 Sorting by dependencies...");
        testCases = TestExecutionPlanner.sort(testCases);
        testCases.forEach(tc -> System.out.println(
                "   " + tc.getId() + " [" + tc.getMethod() + " " + tc.getEndpoint() + "]"
                + " → dependsOn " + (tc.getDependsOn() == null ? "[]" : tc.getDependsOn())));

        // Step 4: Inject role-aware auth
        AuthInjector.inject(testCases, config);

        // Step 5: Build suite
        Suite suite = new Suite();
        Suite.SuiteMeta meta = new Suite.SuiteMeta();
        meta.setName(suiteName);
        meta.setEpic(suiteEpic);
        meta.setFeature(suiteFeature);
        meta.setDescription(suiteDesc);
        suite.setSuite(meta);
        suite.setTestCases(testCases);

        // Step 6: Write JSON
        String json = OpenApiParser.toJson(suite);
        Files.writeString(Path.of(suiteOutput), json);
        System.out.println("\n✅ Test suite written to: " + suiteOutput);
    }

    // -------------------------------------------------------------------------
    // DATA SETUP LOADER
    // -------------------------------------------------------------------------

    /**
     * Loads manually-authored data setup test cases from the path configured
     * via {@code setup.testcases.file} in testsquire.properties.
     * <p>
     * Accepts the same JSON structure as the generated test suite
     * ({@code { "suite": {...}, "testCases": [...] }}) or a bare array of test cases.
     * Returns an empty list when the property is absent or the file does not exist.
     */
    private static List<TestCase> loadDataSetupTestCases(Properties config) {

        String filePath = config.getProperty("setup.testcases.file", "").trim();
        if (filePath.isEmpty()) return List.of();

        Path path = Path.of(filePath).toAbsolutePath();
        if (!Files.exists(path)) {
            System.out.println("⚠️  setup.testcases.file not found: " + path);
            return List.of();
        }

        System.out.println("\n📂 Loading data setup test cases from: " + filePath);
        ObjectMapper mapper = new ObjectMapper();

        // Try suite-wrapper format first, fall back to bare array
        try {
            Suite suite = mapper.readValue(path.toFile(), Suite.class);
            if (suite != null && suite.getTestCases() != null) {
                return suite.getTestCases();
            }
        } catch (Exception ignored) {}

        try {
            TestCase[] arr = mapper.readValue(path.toFile(), TestCase[].class);
            return new ArrayList<>(List.of(arr));
        } catch (Exception e) {
            System.err.println("⚠️  Failed to parse setup.testcases.file '" + filePath + "': " + e.getMessage());
        }

        return List.of();
    }

    // -------------------------------------------------------------------------
    // RUN MODE
    // -------------------------------------------------------------------------

    private static void run() {

        System.out.println("\n▶  MODE: run");

        // Clear previous Allure results so only the latest run is kept in the report
        Path allureResults = Path.of("allure-results");
        try {
            if (Files.exists(allureResults)) {
                try (var entries = Files.walk(allureResults)) {
                    entries.sorted(java.util.Comparator.reverseOrder())
                           .map(Path::toFile)
                           .forEach(java.io.File::delete);
                }
                System.out.println("🧹 Cleared previous allure-results/");
            }
            Files.createDirectories(allureResults);
        } catch (IOException e) {
            System.out.println("⚠️  Could not clear allure-results/: " + e.getMessage());
        }

        LauncherDiscoveryRequest request = LauncherDiscoveryRequestBuilder.request()
                .selectors(DiscoverySelectors.selectClass(ApiTestSuite.class))
                .build();

        SummaryGeneratingListener summaryListener = new SummaryGeneratingListener();

        try (LauncherSession session = LauncherFactory.openSession()) {
            Launcher launcher = session.getLauncher();
            launcher.discover(request);
            launcher.execute(request, summaryListener);
        }

        TestExecutionSummary summary = summaryListener.getSummary();

        System.out.println("\n📊 Test Summary");
        System.out.println("   Tests found:   " + summary.getTestsFoundCount());
        System.out.println("   Tests started: " + summary.getTestsStartedCount());
        System.out.println("   Tests passed:  " + summary.getTestsSucceededCount());
        System.out.println("   Tests failed:  " + summary.getTestsFailedCount());
        System.out.println("   Tests skipped: " + summary.getTestsSkippedCount());

        if (!summary.getFailures().isEmpty()) {
            List<String> failedNames = summary.getFailures().stream()
                    .map(f -> f.getTestIdentifier().getDisplayName()
                            + " — " + f.getException().getMessage())
                    .toList();
            TraceLogger.failureSummary(failedNames);
            summary.getFailures().forEach(f ->
                    TraceLogger.stackTrace(TraceLogger.Channel.EXECUTION, f.getException()));

            System.err.println("\n  FAILED — see logs/test_execution.log for details:");
            failedNames.forEach(n -> System.err.println("  ✗  " + n));
            System.exit(1);
        }

        System.out.println("\n✅ All tests passed.");
    }
}
