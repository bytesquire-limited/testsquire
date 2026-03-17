package com.bytesquire.testsquire.testing.suite;

import com.bytesquire.testsquire.generator.AuthInjector;
import com.bytesquire.testsquire.generator.DependencyPlanner;
import com.bytesquire.testsquire.generator.Suite;
import com.bytesquire.testsquire.logging.TraceLogger;
import com.bytesquire.testsquire.testing.ApiTestRunner;
import com.bytesquire.testsquire.testing.TestCase;
import com.bytesquire.testsquire.testing.TestDataLoader;
import com.bytesquire.testsquire.testing.core.Extractor;
import com.bytesquire.testsquire.testing.core.UiExecutor;
import com.bytesquire.testsquire.testing.core.VariableResolver;
import com.bytesquire.testsquire.testing.schema.SwaggerSchemaLoader;
import io.qameta.allure.*;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class ApiTestSuite extends ApiTestRunner {

    private static final Logger logger = LoggerFactory.getLogger(ApiTestSuite.class);
    private static List<TestCase> allTestCases;
    private static VariableResolver resolver = new VariableResolver(context);
    private static Extractor extractor = new Extractor(context);
    private static UiExecutor uiExecutor;

    // fail-fast support
    private static boolean failFast = false;
    private static volatile boolean failFastTriggered = false;
    private static Set<String> knownIssues = new java.util.HashSet<>();
    private static Set<String> skippedEndpoints = new java.util.HashSet<>();

    // -------------------------
    // LOAD TESTS
    // -------------------------

    @BeforeAll
    public static void loadAllTestSuites() {

        allTestCases = new ArrayList<>();

        // Load testsquire.properties
        java.util.Properties cfg = new java.util.Properties();
        try {
            java.nio.file.Path cfgPath = java.nio.file.Path.of("testsquire.properties");
            if (java.nio.file.Files.exists(cfgPath)) {
                try (java.io.InputStream in = java.nio.file.Files.newInputStream(cfgPath)) {
                    cfg.load(in);
                }
            }
            failFast = Boolean.parseBoolean(cfg.getProperty("test.failFast", "false"));
            String knownIssuesStr = cfg.getProperty("test.knownIssues", "");
            for (String entry : knownIssuesStr.split(",")) {
                String trimmed = entry.trim();
                if (!trimmed.isEmpty()) knownIssues.add(trimmed.toUpperCase());
            }
            String skipStr = cfg.getProperty("test.skip", "");
            for (String entry : skipStr.split(",")) {
                String trimmed = entry.trim();
                if (!trimmed.isEmpty()) skippedEndpoints.add(trimmed.toUpperCase());
            }
        } catch (Exception e) {
            logger.warn("Could not load testsquire.properties: {}", e.getMessage());
        }
        if (failFast) System.out.println("⚡ Fail-fast mode ON — suite will stop on first unexpected failure");
        if (!knownIssues.isEmpty()) System.out.println("⚠️  Known issues (" + knownIssues.size() + "): " + knownIssues);

        SwaggerSchemaLoader.loadExamples(
        	    "src/test/resources/swagger/swagger.json"
        	);

        List<String> suiteFiles = TestDataLoader.discoverTestSuites();

        logger.info("Discovering test suites...");
        logger.info("Found {} test suite files", suiteFiles.size());

        for (String suiteFile : suiteFiles) {
            try {
                List<TestCase> cases = TestDataLoader.loadTestCases(suiteFile);
                allTestCases.addAll(cases);
            } catch (Exception e) {
                logger.error("Failed loading {}: {}", suiteFile, e.getMessage());
            }
        }

        if (allTestCases.isEmpty()) {
            throw new RuntimeException("No test cases loaded!");
        }

        // Load data setup test cases from configured file (if any).
        // The file is re-read fresh at runtime so changes take effect without
        // regenerating the test suite. If the same IDs are already embedded in
        // the generated JSON (from a previous generate run), the file version wins.
        String setupFile = cfg.getProperty("setup.testcases.file", "").trim();
        if (!setupFile.isEmpty()) {
            java.nio.file.Path setupPath = java.nio.file.Path.of(setupFile);
            if (java.nio.file.Files.exists(setupPath)) {
                try {
                    com.fasterxml.jackson.databind.ObjectMapper mapper =
                            new com.fasterxml.jackson.databind.ObjectMapper();
                    List<TestCase> setupCases;
                    try {
                        Suite s = mapper.readValue(setupPath.toFile(), Suite.class);
                        setupCases = (s != null && s.getTestCases() != null)
                                ? s.getTestCases() : new ArrayList<>();
                    } catch (Exception ex) {
                        TestCase[] arr = mapper.readValue(setupPath.toFile(), TestCase[].class);
                        setupCases = new ArrayList<>(java.util.Arrays.asList(arr));
                    }
                    if (!setupCases.isEmpty()) {
                        // Remove any embedded copies (same IDs) then prepend fresh ones
                        Set<String> setupIds = setupCases.stream()
                                .map(TestCase::getId)
                                .collect(java.util.stream.Collectors.toSet());
                        allTestCases.removeIf(tc -> setupIds.contains(tc.getId()));
                        allTestCases.addAll(0, setupCases);
                        System.out.println("📋 Data setup (runtime): " + setupCases.size()
                                + " test cases loaded from setup.testcases.file");
                    }
                } catch (Exception e) {
                    logger.warn("Could not load setup.testcases.file '{}': {}", setupFile, e.getMessage());
                }
            } else {
                logger.warn("setup.testcases.file not found: {}",
                        java.nio.file.Path.of(setupFile).toAbsolutePath());
            }
        }

        // Re-inject auth for any data setup TCs loaded fresh from file.
        // TCs already carrying an Authorization header are skipped by AuthInjector,
        // so this is safe to call on the full list.
        AuthInjector.inject(allTestCases, cfg);

        DependencyPlanner.resolve(allTestCases);
        allTestCases = sortByDependencies(allTestCases);

        TraceLogger.section(TraceLogger.Channel.EXECUTION, "Execution Order");
        allTestCases.stream()
                .filter(TestCase::isEnabled)
                .forEach(tc -> TraceLogger.exec(
                    String.format("  %-8s  %-7s  %s", tc.getId(), tc.getMethod(), tc.getEndpoint())
                ));
        TraceLogger.blank(TraceLogger.Channel.EXECUTION);

        System.out.println("Test suite loaded: " + allTestCases.stream().filter(TestCase::isEnabled).count() + " test cases — see logs/test_execution.log for details");
    }

    static Stream<TestCase> allTestCaseProvider() {
        return allTestCases.stream().filter(TestCase::isEnabled);
    }

    // -------------------------
    // TEST EXECUTION
    // -------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("allTestCaseProvider")
    @Order(1)
    public void runTest(TestCase testCase) {

        // Abort immediately if a previous test triggered fail-fast
        if (failFast && failFastTriggered) {
            System.out.printf("  ⏭ %-8s  SKIPPED (fail-fast)%n", testCase.getId());
            org.junit.jupiter.api.Assumptions.assumeTrue(false, "Fail-fast: earlier test failed");
        }

        // Skip endpoints listed in test.skip (runtime, no regeneration needed)
        String tcTemplate = testCase.getTemplateEndpoint() != null
                ? testCase.getTemplateEndpoint() : testCase.getEndpoint();
        String tcKey = (testCase.getMethod() + " " + tcTemplate).toUpperCase();
        if (skippedEndpoints.contains(tcKey)) {
            System.out.printf("  ⏭ %-8s  SKIPPED (test.skip)%n", testCase.getId());
            org.junit.jupiter.api.Assumptions.assumeTrue(false, "Skipped via test.skip: " + tcKey);
        }

        String testId = testCase.getId();

        Allure.step("Execute Test Case: " + testCase.getName());

        Allure.label("testId", testId);

        if (testCase.getTags() != null && !testCase.getTags().isEmpty()) {
            Allure.feature(testCase.getTags().get(0));
        }

        Allure.story(testCase.getName());

        Allure.parameter("Endpoint", testCase.getEndpoint());
        Allure.parameter("Method", testCase.getMethod());

        try {

            TraceLogger.testStart(testId, testCase.getName(), testCase.getMethod(), testCase.getEndpoint());
            System.out.printf("  ► %-8s  %s  %s%n", testId, testCase.getMethod(), testCase.getEndpoint());

            checkDependencies(testCase);

            // -------------------------
            // UI EXECUTION (OPTIONAL)
            // -------------------------

            if (testCase.getUiSteps() != null && !testCase.getUiSteps().isEmpty()) {

                if (uiExecutor == null) {
                    uiExecutor = new UiExecutor(context);
                }

                Allure.step("Execute UI Steps");
                uiExecutor.execute(testId, testCase.getUiSteps());
                return;
            }

            // -------------------------
            // RESOLVE VARIABLES
            // -------------------------

            String endpoint;
            Map<String,Object> headers;
            Map<String,Object> queryParams;
            Object body;

            Allure.step("Resolve dynamic variables", () -> {

            });
            endpoint = resolver.resolveString(testCase.getEndpoint());
            TraceLogger.resolvedEndpoint(testCase.getEndpoint(), endpoint);

            headers = resolver.resolveMap(testCase.getHeaders());
            queryParams = resolver.resolveMap(testCase.getQueryParams());
            body = resolver.resolveObject(testCase.getBody());

            // Log the full resolved request body so failures are easy to diagnose
            try {
                String bodyJson = new com.fasterxml.jackson.databind.ObjectMapper()
                        .writerWithDefaultPrettyPrinter().writeValueAsString(body);
                TraceLogger.exec("  request body:\n" + bodyJson);
            } catch (Exception ignored) {}

            // -------------------------
            // EXECUTE REQUEST
            // -------------------------

            Response response = Allure.step("Call API", () ->

                    executeRequest(
                            testCase.getMethod(),
                            endpoint,
                            headers,
                            queryParams,
                            body
                    )
            );

            // -------------------------
            // ATTACH REQUEST / RESPONSE
            // -------------------------

            Allure.addAttachment("Request Endpoint", endpoint);

            try {
                String bodyJson = new com.fasterxml.jackson.databind.ObjectMapper()
                        .writerWithDefaultPrettyPrinter().writeValueAsString(body);
                Allure.addAttachment("Request Body", "application/json", bodyJson, ".json");
            } catch (Exception ignored) {}

            Allure.addAttachment(
                    "Response Body",
                    "application/json",
                    response.getBody().asPrettyString(),
                    ".json"
            );

            // -------------------------
            // VALIDATE RESPONSE
            // -------------------------

            Allure.step("Validate API Response", () -> {
                validateResponse(response, testCase);
            });

            // -------------------------
            // EXTRACT VARIABLES
            // -------------------------

            Allure.step("Extract response variables", () -> {
                extractor.extract(testId, response, testCase.getExtract());
            });
            TraceLogger.recordResult(testId, testCase.getName(), testCase.getMethod(), testCase.getEndpoint(), true, null);
            System.out.printf("  ✓ %-8s  PASSED%n", testId);

        } catch (Throwable e) {

            String message = "FAILED: " + testId + " - " + testCase.getName();
            TraceLogger.recordResult(testId, testCase.getName(), testCase.getMethod(), testCase.getEndpoint(), false, e.getMessage());
            TraceLogger.stackTrace(TraceLogger.Channel.EXECUTION, e);

            Allure.addAttachment(
                    "Failure Reason",
                    e.getMessage()
            );

            String template = testCase.getTemplateEndpoint() != null
                    ? testCase.getTemplateEndpoint() : testCase.getEndpoint();
            System.err.printf("  ✗ %-8s  FAILED  — %s%n", testId, e.getMessage());
            System.err.printf("             To mark as known issue add to test.knownIssues: %s %s%n",
                    testCase.getMethod(), template);

            context.markFailed(testId);
            String key = (testCase.getMethod() + " " + template).toUpperCase();
            boolean isKnownIssue = knownIssues.contains(key);
            if (isKnownIssue) {
                Allure.label("known_issue", "true");
                System.err.printf("  ⚠ %-8s  KNOWN ISSUE — continuing%n", testId);
            } else if (failFast) {
                failFastTriggered = true;
                System.err.println("  ⚡ Fail-fast triggered — stopping suite after " + testId);
            }
            throw new RuntimeException(message, e);
        }
    }
    
    // -------------------------
    // DEPENDENCY CHECK
    // -------------------------

    private void checkDependencies(TestCase testCase) {
        if (testCase.getDependsOn() == null) return;

        for (String dep : testCase.getDependsOn()) {
            // simple check: ensure data exists
            // (you can enhance later with pass/fail tracking)
            try {
                context.resolve(dep + ".dummyCheck");
            } catch (Exception ignored) {
                // dependency might still be valid if extraction exists
            }
        }
    }

    // -------------------------
    // REQUEST EXECUTION
    // -------------------------

    private Response executeRequest(
            String method,
            String endpoint,
            Map<String, Object> headers,
            Map<String, Object> queryParams,
            Object body
    ) {
    	Allure.addAttachment(
    	        "HTTP Request",
    	        method + " " + endpoint
    	);
        RequestSpecification request = given()
                .log().all()
                .contentType("application/json");

        if (headers != null) headers.forEach(request::header);
        if (queryParams != null) queryParams.forEach(request::queryParam);
        if (body != null) request.body(body);

        TraceLogger.exec("  → " + method + "  " + endpoint);

        Response response = switch (method.toUpperCase()) {
            case "GET" -> request.get(endpoint);
            case "POST" -> request.post(endpoint);
            case "PUT" -> request.put(endpoint);
            case "DELETE" -> request.delete(endpoint);
            case "PATCH" -> request.patch(endpoint);
            default -> throw new RuntimeException("Unsupported method: " + method);
        };

        TraceLogger.exec("  ← HTTP " + response.getStatusCode());
        response.then().log().all();

        return response;
    }

    // -------------------------
    // VALIDATION
    // -------------------------

    private void validateResponse(Response response, TestCase testCase) {

        int actual = response.getStatusCode();
        int expected = testCase.getExpectedStatus();
        Allure.parameter("Expected Status", testCase.getExpectedStatus());
        Allure.parameter("Actual Status", response.getStatusCode());
        if (actual != expected) {
            throw new AssertionError(
                    "❌ Expected: " + expected + " but got: " + actual +
                            "\nResponse: " + response.getBody().asString()
            );
        }

        TraceLogger.httpStatus(actual, expected);

        // Skip response body validation when the body is empty (e.g. 200 No Content)
        String responseBody = response.getBody().asString();
        boolean hasBody = responseBody != null && !responseBody.isBlank();

        if (hasBody && testCase.getExpectedResponse() != null) {
            testCase.getExpectedResponse().forEach((key, value) -> {
            	if ("<exists>".equals(value)) {
            	    response.then().body(key, notNullValue());
            	}
            	else if ("<nullable>".equals(value)) {
            	    response.then().body(key, anything());
            	}
            	else if ("<notExists>".equals(value)) {
            	    response.then().body(key, anyOf(nullValue(), emptyString()));
            	}
            	else {
            	    response.then().body(key, equalTo(value));
            	}
                TraceLogger.exec("  ✓  assert  " + key);
            });
        }
    }

    // -------------------------
    // DEPENDENCY SORT
    // -------------------------

    private static List<TestCase> sortByDependencies(List<TestCase> testCases) {

        List<TestCase> sorted = new ArrayList<>();
        Set<String> completed = new HashSet<>();
        Map<String, TestCase> map = new HashMap<>();

        testCases.forEach(tc -> map.put(tc.getId(), tc));

        for (TestCase tc : testCases) {
            add(tc, map, sorted, completed, new HashSet<>());
        }

        return sorted;
    }

    private static void add(
            TestCase tc,
            Map<String, TestCase> map,
            List<TestCase> sorted,
            Set<String> done,
            Set<String> visiting) {

        if (done.contains(tc.getId())) return;

        if (visiting.contains(tc.getId())) {
            TraceLogger.plan("  CIRCULAR CHAIN: " + visiting + " → " + tc.getId());
            throw new RuntimeException("Circular dependency: " + tc.getId());
        }

        visiting.add(tc.getId());

        if (tc.getDependsOn() != null) {
            for (String dep : tc.getDependsOn()) {
                add(map.get(dep), map, sorted, done, visiting);
            }
        }

        visiting.remove(tc.getId());

        if (!sorted.contains(tc)) {
            sorted.add(tc);
        }
        done.add(tc.getId());
    }
    
    @AfterAll
    public static void summary() {
        TraceLogger.printTestSummary();
        if (!context.getFailedTests().isEmpty()) {
            System.err.println("\n  FAILED TESTS — see logs/test_results.log for details:");
            context.getFailedTests().forEach(t -> System.err.println("  ✗  " + t));
        }
    }
}