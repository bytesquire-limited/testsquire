package com.bytesquire.testsquire.testing;

import com.bytesquire.testsquire.logging.TraceLogger;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public class TestDataLoader {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Resolves an input stream for a resource path.
     * Tries the classpath first (works under mvn test / surefire),
     * then falls back to the filesystem under src/test/resources/
     * (works when running via exec:java or a fat-jar).
     */
    private static InputStream openStream(String jsonFilePath) throws IOException {
        InputStream in = TestDataLoader.class.getClassLoader().getResourceAsStream(jsonFilePath);
        if (in != null) return in;

        // Filesystem fallback — covers exec:java and java -jar
        Path fsPath = Path.of("src/test/resources").resolve(jsonFilePath);
        if (Files.exists(fsPath)) {
            TraceLogger.exec("  (classpath miss — loading from filesystem: " + fsPath + ")");
            return Files.newInputStream(fsPath);
        }

        throw new RuntimeException("Test file not found: " + jsonFilePath
                + "  (tried classpath and " + fsPath.toAbsolutePath() + ")");
    }

    /**
     * Load test suite from JSON file
     */
    public static TestSuite loadTestSuite(String jsonFilePath) throws Exception {

        InputStream inputStream = openStream(jsonFilePath);

        TestSuite suite = objectMapper.readValue(inputStream, TestSuite.class);

        // Apply suite metadata to test cases
        if (suite.getSuite() != null && suite.getTestCases() != null) {

            suite.getTestCases().forEach(testCase -> {

                if (testCase.getEpic() == null) {
                    testCase.setEpic(suite.getSuite().getEpic());
                }

                if (testCase.getFeature() == null) {
                    testCase.setFeature(suite.getSuite().getFeature());
                }

                if (testCase.getSeverity() == null) {
                    testCase.setSeverity("NORMAL");
                }
            });
        }

        return suite;
    }

    /**
     * Load test cases from JSON file
     * Supports both suite format and legacy array format
     */
    public static List<TestCase> loadTestCases(String jsonFilePath) throws Exception {

        try {

            TraceLogger.exec("  load  " + jsonFilePath);

            TestSuite suite = loadTestSuite(jsonFilePath);

            if (suite.getTestCases() == null) {
                return new ArrayList<>();
            }

            return suite.getTestCases();

        } catch (Exception e) {

            // fallback for legacy array format
            try (InputStream inputStream = openStream(jsonFilePath)) {
                TestCase[] testCasesArray = objectMapper.readValue(inputStream, TestCase[].class);
                return List.of(testCasesArray);
            }
        }
    }

    /**
     * Discover all test suite files inside:
     * src/test/resources/testcases
     */
    public static List<String> discoverTestSuites() {

        List<String> suites = new ArrayList<>();

        Path dir = Paths.get("src/test/resources/testcases");

        try (DirectoryStream<Path> stream =
                     Files.newDirectoryStream(dir, "*.json")) {

            for (Path path : stream) {

                suites.add("testcases/" + path.getFileName().toString());
            }

        } catch (IOException e) {

            throw new RuntimeException(
                    "Failed to scan testcases directory", e);
        }

        Collections.sort(suites);

        return suites;
    }
}