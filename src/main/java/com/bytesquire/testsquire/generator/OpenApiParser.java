package com.bytesquire.testsquire.generator;

import com.bytesquire.testsquire.testing.TestCase;
import com.bytesquire.testsquire.logging.TraceLogger;
import org.yaml.snakeyaml.Yaml;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

public class OpenApiParser {

    private Map<String, Object> openApi;
    private List<String> enabledTags;
    private Set<String> disabledEndpoints;
    
    public OpenApiParser(InputStream yamlStream) {

        // Load OpenAPI YAML
        Yaml yaml = new Yaml();
        this.openApi = yaml.load(yamlStream);

        // Load enabled tags from properties
        this.enabledTags = loadEnabledTags();
        this.disabledEndpoints = loadDisabledEndpoints();
    }

    /**
     * Generates TestCases from OpenAPI paths
     */
    public List<TestCase> generateTestCases() {

        List<TestCase> testCases = new ArrayList<>();
        Map<String,TestCase> testCasesById = new HashMap<String, TestCase>();
        Map<String, Object> paths = getPaths();
        Map<String, Object> schemas = getSchemas();
        Map<String, Object> responses = getResponses();

        TraceLogger.section(TraceLogger.Channel.GENERATION, "Test Case Generation");

        Map<String, Map<String, Object>> context = new LinkedHashMap<>();

        // Tracks which response fields have already been claimed by an earlier test case.
        // Each field is extracted (made available as {{TC_xxx.field}}) only once —
        // by the first (creation) endpoint that produces it.
        Set<String> claimedExtractFields = new LinkedHashSet<>();

        for (String path : paths.keySet()) {

            if (disabledEndpoints.contains(path)) {
                TraceLogger.gen("  SKIP  " + path + "  (disabled.endpoints)");
                continue;
            }
            
            Map<String, Object> methods = cast(paths.get(path));

            for (String method : methods.keySet()) {

                Map<String, Object> details = cast(methods.get(method));

                if (!isTagEnabled(details)) {
                    TraceLogger.gen("  SKIP  " + method.toUpperCase() + "  " + path + "  (tag not in test.tags)");
                    continue;
                }
                /*
                TestCase testCase = Utility.buildTestCase(
                        path,
                        method,
                        details,
                        schemas,
                        responses,
                        context
                );
				*/
                TestCase testCase = TestCaseBuilder.build(
                        path,
                        method,
                        details,
                        schemas,
                        responses,
                        context,
                        testCasesById,
                        claimedExtractFields
                );

                // Parse required roles from swagger security scopes
                testCase.setRequiredRoles(extractRequiredRoles(details));

                testCasesById.put(testCase.getId(), testCase);
                testCases.add(testCase);

                if (testCase.getExtract() != null && !testCase.getExtract().isEmpty()) {
                	Map<String,Object> extractFields = new LinkedHashMap<>();

                	for(String field : testCase.getExtract().keySet()) {
                	    extractFields.put(field, "<placeholder>");
                	}

                	context.put(testCase.getId(), extractFields);
                }
            }
        }

        // Log generated test list
        TraceLogger.section(TraceLogger.Channel.GENERATION, "Generated Test Cases");
        String[] genHeaders = { "ID", "METHOD", "ENDPOINT", "NAME" };
        List<String[]> genRows = new ArrayList<>();
        for (TestCase tc : testCases) {
            genRows.add(new String[]{ tc.getId(), tc.getMethod(), tc.getEndpoint(), tc.getName() });
        }
        TraceLogger.renderTable(TraceLogger.Channel.GENERATION, genHeaders, genRows);
        TraceLogger.blank(TraceLogger.Channel.GENERATION);

        return testCases;
    }

    private Properties loadConfig() {
        Properties props = new Properties();
        Path configPath = Path.of("testsquire.properties");
        if (Files.exists(configPath)) {
            try (InputStream in = Files.newInputStream(configPath)) {
                props.load(in);
            } catch (IOException e) {
                throw new RuntimeException("Failed to load testsquire.properties", e);
            }
        }
        return props;
    }

    private Set<String> loadDisabledEndpoints() {
        String disabled = loadConfig().getProperty("disabled.endpoints", "");
        return Arrays.stream(disabled.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    /**
     * Load enabled tags from testsquire.properties in current working directory
     */
    private List<String> loadEnabledTags() {
        String tagString = loadConfig().getProperty("test.tags", "");
        List<String> listedTestTags = Arrays.stream(tagString.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
        TraceLogger.section(TraceLogger.Channel.GENERATION, "Tag Filter Configuration");
        TraceLogger.gen(listedTestTags.isEmpty()
                ? "  test.tags = (empty — all tags included)"
                : "  test.tags = " + String.join(", ", listedTestTags));
        return listedTestTags;
    }

    /**
     * Checks if endpoint tags match enabled tags
     */
    private boolean isTagEnabled(Map<String, Object> details) {

        List<String> tags = (List<String>) details.get("tags");

        if (tags == null || tags.isEmpty()) {
            return false;
        }

        return tags.stream().anyMatch(enabledTags::contains);
    }

    /**
     * Extract paths section
     */
    private Map<String, Object> getPaths() {
        return cast(openApi.get("paths"));
    }

    /**
     * Extract schemas section
     */
    private Map<String, Object> getSchemas() {

        Map<String, Object> components = cast(openApi.get("components"));

        if (components == null) {
            return Collections.emptyMap();
        }

        return cast(components.getOrDefault("schemas", Collections.emptyMap()));
    }

    /**
     * Extract responses section
     */
    private Map<String, Object> getResponses() {

        Map<String, Object> components = cast(openApi.get("components"));

        if (components == null) {
            return Collections.emptyMap();
        }

        return cast(components.getOrDefault("responses", Collections.emptyMap()));
    }

    /**
     * Reads security scopes from an operation and returns them as a list of role names.
     * Handles the OpenAPI format:
     *   security:
     *     - bearerAuth:
     *         - ROLE_ADMIN
     *         - ROLE_USER
     */
    private List<String> extractRequiredRoles(Map<String, Object> operation) {

        Object securityObj = operation.get("security");

        if (!(securityObj instanceof List<?> securityList) || securityList.isEmpty())
            return List.of();

        // Take the first security requirement entry
        Object first = securityList.get(0);

        if (!(first instanceof Map<?,?> secMap))
            return List.of();

        // The values are the scope lists (one per scheme, e.g. "bearerAuth")
        for (Object scopes : secMap.values()) {
            if (scopes instanceof List<?> scopeList) {
                return scopeList.stream()
                        .filter(s -> s instanceof String)
                        .map(s -> (String) s)
                        .toList();
            }
        }

        return List.of();
    }

    /**
     * Utility cast helper
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> cast(Object obj) {
        return obj == null ? Collections.emptyMap() : (Map<String, Object>) obj;
    }

    /**
     * Utility method to convert object to pretty JSON
     */
    public static String toJson(Object obj) throws Exception {

        ObjectMapper mapper = new ObjectMapper();

        return mapper
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(obj);
    }
}