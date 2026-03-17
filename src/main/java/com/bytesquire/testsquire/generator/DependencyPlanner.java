package com.bytesquire.testsquire.generator;

import com.bytesquire.testsquire.logging.TraceLogger;
import com.bytesquire.testsquire.testing.TestCase;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.ArrayList;



public class DependencyPlanner {

    private static final Pattern PLACEHOLDER_PATTERN =
            Pattern.compile("\\{\\{([A-Za-z0-9_\\.]+)\\}\\}");

    private static final Pattern PATH_VAR_PATTERN =
            Pattern.compile("\\{([A-Za-z0-9_]+)\\}");

    public static void resolve(List<TestCase> testCases) {

        /*
         * PASS 1 — collect producers for extracted variables
         */

        TraceLogger.section(TraceLogger.Channel.DEPENDENCY, "Pass 1 — Producer Discovery");

        Map<String, List<TestCase>> variableProducers = new HashMap<>();

        for (TestCase tc : testCases) {

            if (tc.getExtract() == null) continue;

            // DATA_SETUP_ TCs are always producers — they're manually authored to supply
            // reference data (e.g. a GET that fetches an existing country's ID).
            // For all other TCs only CREATE/UPDATE operations produce data.
            boolean isDataSetup = tc.getId() != null && tc.getId().startsWith("DATA_SETUP_");
            if (!isDataSetup) {
                OperationIntent intent = OperationIntentResolver.resolve(tc);
                if (intent != OperationIntent.CREATE && intent != OperationIntent.UPDATE) continue;
            }

            for (String var : tc.getExtract().keySet()) {

                variableProducers
                        .computeIfAbsent(var, k -> new ArrayList<>())
                        .add(tc);
            }
        }

        if (variableProducers.isEmpty()) {
            TraceLogger.dep("  (no variable producers found)");
        } else {
            String[] headers = { "VARIABLE", "PRODUCER ID", "METHOD", "ENDPOINT" };
            List<String[]> rows = new ArrayList<>();
            variableProducers.forEach((var, producers) ->
                producers.forEach(p -> rows.add(new String[]{
                    var, p.getId(), p.getMethod(), p.getEndpoint()
                }))
            );
            TraceLogger.renderTable(TraceLogger.Channel.DEPENDENCY, headers, rows);
            TraceLogger.blank(TraceLogger.Channel.DEPENDENCY);
        }

        /*
         * PASS 2 — schema based dependency inference
         */

        TraceLogger.section(TraceLogger.Channel.DEPENDENCY, "Pass 2 — Schema-Based Dependency Inference");

        for (TestCase tc : testCases) {
            inferDependenciesFromSchema(tc, variableProducers);
        }

        /*
         * PASS 3 — replace path variables
         */

        TraceLogger.section(TraceLogger.Channel.DEPENDENCY, "Pass 3 — Path Variable Replacement");

        List<String[]> pathVarRows = new ArrayList<>();

        for (TestCase tc : testCases) {

            String endpoint = tc.getEndpoint();

            if (endpoint == null) continue;

            Matcher matcher = PATH_VAR_PATTERN.matcher(endpoint);
            StringBuffer updated = new StringBuffer();

            while (matcher.find()) {

                String var = matcher.group(1);

                // silent=true — producer selection is already logged in Pass 2
                TestCase producer = selectProducer(var, tc, variableProducers, false);

                if (producer != null) {

                    String replacementField =
                            isGenericIdField(var) ? findReplacementField(producer, tc, variableProducers) : var;

                    String replacement =
                            "{{" + producer.getId() + "." + replacementField + "}}";

                    pathVarRows.add(new String[]{
                        tc.getId(),
                        tc.getMethod(),
                        "{" + var + "}",
                        endpoint,
                        replacement,
                        producer.getId()
                    });

                    matcher.appendReplacement(updated, replacement);

                } else {

                    matcher.appendReplacement(updated, matcher.group(0));
                }
            }

            matcher.appendTail(updated);
            tc.setEndpoint(updated.toString());
        }

        if (pathVarRows.isEmpty()) {
            TraceLogger.dep("  (no path variables resolved)");
        } else {
            String[] headers = { "TC", "METHOD", "PATH VAR", "ORIGINAL ENDPOINT", "RESOLVES TO", "PRODUCER" };
            TraceLogger.renderTable(TraceLogger.Channel.DEPENDENCY, headers, pathVarRows);
        }
        TraceLogger.blank(TraceLogger.Channel.DEPENDENCY);

        /*
         * PASS 4 — detect dependencies
         */

        TraceLogger.section(TraceLogger.Channel.DEPENDENCY, "Pass 4 — Dependency Detection");

        for (TestCase tc : testCases) {

            Set<String> dependencies = new LinkedHashSet<>();

            scanObject(tc.getEndpoint(), dependencies);
            scanObject(tc.getBody(), dependencies);
            scanObject(tc.getQueryParams(), dependencies);
            scanObject(tc.getHeaders(), dependencies);

            Set<String> merged = new LinkedHashSet<>();

            if (tc.getDependsOn() != null)
                merged.addAll(tc.getDependsOn());

            merged.addAll(dependencies);

            merged.remove(tc.getId()); // prevent self dependency

            tc.setDependsOn(new ArrayList<>(merged));
        }

        // Final dependency graph
        TraceLogger.depGraph(testCases, "Final Dependency Graph");
    }

    private static String findReplacementField(
            TestCase producer,
            TestCase current,
            Map<String, List<TestCase>> variableProducers) {

        // Return the first *Id field the producer extracts — the producer was already
        // resource-matched by findAliasProducers so no second resource check is needed.
        if (producer.getExtract() != null) {
            for (String field : producer.getExtract().keySet()) {
                if (field.endsWith("Id")) {
                    return field;
                }
            }
        }

        return "id";
    }

    /*
     * Infer dependencies for request body / query params
     */

    private static void inferDependenciesFromSchema(
            TestCase tc,
            Map<String, List<TestCase>> variableProducers) {

        resolveMap(tc.getBody(), tc, variableProducers);

        if (tc.getQueryParams() != null) {

            Map<String, String> query = tc.getQueryParams();

            for (String field : new ArrayList<>(query.keySet())) {

                String value = query.get(field);
                if (value != null && value.contains("{{")) continue;

                // Try exact match against producers
                TestCase producer = selectProducer(field, tc, variableProducers, false);

                if (producer != null) {
                    query.put(field, "{{" + producer.getId() + "." + field + "}}");
                    continue;
                }

                // Suffix match: query param "token" → extracted field "editToken"
                // Only applies to linking-style suffixes (id, token, key, code, ref, type).
                // Generic dimension words like "size", "page", "count" are excluded to
                // prevent false matches against e.g. servingSize, portionSize, etc.
                String fieldLower = field.toLowerCase();
                if (isLinkingSuffix(fieldLower)) {
                    for (Map.Entry<String, List<TestCase>> entry : variableProducers.entrySet()) {
                        String producedField = entry.getKey();
                        if (producedField.toLowerCase().endsWith(fieldLower) && !producedField.equalsIgnoreCase(field)) {
                            TestCase suffixProducer = selectProducer(producedField, tc, variableProducers, true);
                            if (suffixProducer != null) {
                                query.put(field, "{{" + suffixProducer.getId() + "." + producedField + "}}");
                                break;
                            }
                        }
                    }
                }
            }
        }
    }

    /*
     * Recursive map resolver (handles nested objects + arrays)
     */

    private static void resolveMap(
            Object obj,
            TestCase tc,
            Map<String, List<TestCase>> variableProducers) {

        if (obj == null) return;

        if (obj instanceof Map<?,?> map) {

            Map<String,Object> m = (Map<String,Object>) map;

            for (String field : m.keySet()) {

                Object value = m.get(field);

                if (field.endsWith("Id")) {

                    TestCase producer =
                            selectProducer(field, tc, variableProducers);

                    if (producer != null &&
                            !(value instanceof String s && s.contains("{{"))) {

                        m.put(field,
                                "{{" + producer.getId() + "." + field + "}}");
                        continue;
                    }
                }

                resolveMap(value, tc, variableProducers);
            }
        }

        else if (obj instanceof List<?> list) {

            for (Object item : list) {
                resolveMap(item, tc, variableProducers);
            }
        }
    }

    /*
     * Choose best producer for variable
     */
    private static TestCase selectProducer(
            String field,
            TestCase current,
            Map<String, List<TestCase>> variableProducers) {
        return selectProducer(field, current, variableProducers, true);
    }

    private static TestCase selectProducer(
            String field,
            TestCase current,
            Map<String, List<TestCase>> variableProducers,
            boolean log) {

        List<TestCase> producers = variableProducers.get(field);

        // Generic {id} path var: try alias producers from the same resource
        if (producers == null && isGenericIdField(field)) {
            producers = findAliasProducers(field, current, variableProducers);
        }

        if (producers == null) return null;

        TestCase best = null;
        int bestScore = Integer.MAX_VALUE;

        for (TestCase candidate : producers) {

            if (candidate.getId().equals(current.getId()))
                continue;

            int score = producerScore(candidate);

            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        if (best != null && log) {
            TraceLogger.producerPicked(field, best.getId(), current.getId(), best.getEndpoint());
        }
        return best;
    }

    /*
     * Producer ranking (POST creators preferred)
     */

    private static int producerScore(TestCase tc) {

        String method = tc.getMethod();

        if ("POST".equals(method)) return 1;
        if ("PUT".equals(method) || "PATCH".equals(method)) return 2;
        if ("GET".equals(method)) return 3;

        return 10;
    }

    private static String extractResource(String endpoint) {

        if (endpoint == null || endpoint.isBlank())
            return "";

        String[] parts = endpoint.split("/");

        List<String> meaningful = new ArrayList<>();

        for (String part : parts) {

            if (part == null || part.isBlank())
                continue;

            if (part.startsWith("{") || part.startsWith("{{"))
                continue;

            meaningful.add(part.toLowerCase());
        }

        if (meaningful.isEmpty())
            return "";

        return meaningful.get(meaningful.size() - 1);
    }

    /**
     * Returns the path segment immediately before the first path variable.
     * Used to identify which resource a generic {@code {id}} refers to.
     *
     * <pre>
     *   /api/restaurants/{id}/ratings  →  "restaurants"
     *   /api/restaurants/{id}          →  "restaurants"
     *   /api/restaurants               →  "restaurants"  (no variable, falls back to last segment)
     * </pre>
     */
    private static String extractParentResource(String endpoint) {

        if (endpoint == null || endpoint.isBlank())
            return "";

        String[] parts = endpoint.split("/");
        String lastMeaningful = "";

        for (String part : parts) {

            if (part == null || part.isBlank())
                continue;

            if (part.startsWith("{") || part.startsWith("{{")) {
                // Return the segment that came just before this variable
                if (!lastMeaningful.isBlank())
                    return lastMeaningful;
            }

            lastMeaningful = part.toLowerCase();
        }

        // No path variable found — fall back to the last meaningful segment
        return lastMeaningful;
    }

    private static boolean isGenericIdField(String field) {
        return field != null && field.equalsIgnoreCase("id");
    }

    /**
     * Returns true if the field name is a "linking" suffix that should be
     * resolved via cross-TC dependency (e.g. "token", "id", "key").
     * Primitive/pagination words like "size", "page", "count" return false
     * so they are never overridden by suffix matching.
     */
    private static boolean isLinkingSuffix(String fieldLower) {
        return fieldLower.endsWith("id") || fieldLower.endsWith("token")
                || fieldLower.endsWith("key") || fieldLower.endsWith("code")
                || fieldLower.endsWith("ref") || fieldLower.endsWith("type");
    }

    private static List<TestCase> findAliasProducers(
            String field,
            TestCase current,
            Map<String, List<TestCase>> variableProducers) {

        if (!isGenericIdField(field))
            return null;

        // Use the segment immediately BEFORE the {id} variable as the resource name.
        // e.g. /api/restaurants/{id}/ratings → "restaurants" (not "ratings")
        String currentResource = extractParentResource(current.getEndpoint());

        if (currentResource.isBlank())
            return null;

        List<TestCase> matches = new ArrayList<>();

        for (Map.Entry<String, List<TestCase>> entry : variableProducers.entrySet()) {

            String candidateField = entry.getKey();

            if (!candidateField.endsWith("Id"))
                continue;

            for (TestCase producer : entry.getValue()) {

                String producerResource = extractResource(producer.getEndpoint());

                if (currentResource.equals(producerResource)) {
                    matches.add(producer);
                }
            }
        }

        return matches.isEmpty() ? null : matches;
    }

    /*
     * Scan object for placeholders
     */

    private static void scanObject(Object obj, Set<String> dependencies) {

        if (obj == null) return;

        if (obj instanceof Map<?,?> map) {

            for (Object value : map.values()) {
                scanObject(value, dependencies);
            }

        } else if (obj instanceof List<?> list) {

            for (Object item : list) {
                scanObject(item, dependencies);
            }

        } else if (obj instanceof String str) {

            Matcher matcher = PLACEHOLDER_PATTERN.matcher(str);

            while (matcher.find()) {

                String placeholder = matcher.group(1);

                if (placeholder.startsWith("TC_")
                        || placeholder.startsWith("DATA_SETUP_")
                        || placeholder.startsWith("SETUP_")) {

                    String tcId = placeholder.split("\\.")[0];
                    dependencies.add(tcId);
                }
            }
        }
    }
}