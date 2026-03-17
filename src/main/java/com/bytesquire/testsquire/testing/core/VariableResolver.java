package com.bytesquire.testsquire.testing.core;

import com.bytesquire.testsquire.logging.TraceLogger;
import com.bytesquire.testsquire.testing.schema.SchemaContext;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class VariableResolver {

    // runtime variables {{...}}
    private static final Pattern RUNTIME_PATTERN =
            Pattern.compile("\\{\\{([^}]+)}}");

    // path variables {...}
    private static final Pattern PATH_PATTERN =
            Pattern.compile("\\{([^{}]+)}");

    private final ExecutionContext context;

    public VariableResolver(ExecutionContext context) {
        this.context = context;
    }

    public String resolveString(String input) {

        if (input == null) return null;

        String resolved = resolveRuntimeVariables(input);
        resolved = resolvePathVariables(resolved);

        return resolved;
    }

    private String resolveRuntimeVariables(String input) {

        Matcher matcher = RUNTIME_PATTERN.matcher(input);
        StringBuffer result = new StringBuffer();

        while (matcher.find()) {

            String key = matcher.group(1).trim();
            Object value = context.resolve(key);

            if (value == null) {
                throw new RuntimeException("No value found for: " + key);
            }

            TraceLogger.varResolved(key, value);

            matcher.appendReplacement(
                    result,
                    Matcher.quoteReplacement(value.toString())
            );
        }

        matcher.appendTail(result);

        return result.toString();
    }

    private String resolvePathVariables(String input) {

        Matcher matcher = PATH_PATTERN.matcher(input);
        StringBuffer result = new StringBuffer();

        while (matcher.find()) {

            String var = matcher.group(1).trim();

            // skip if this was already a runtime variable
            if (var.startsWith("{")) {
                matcher.appendReplacement(result, matcher.group(0));
                continue;
            }

            Object example = SchemaContext.getExample(var);

            if (example != null) {

                TraceLogger.pathVarResolved(var, example, false);

                matcher.appendReplacement(
                        result,
                        Matcher.quoteReplacement(example.toString())
                );

            } else {

                TraceLogger.pathVarResolved(var, 1, true);

                matcher.appendReplacement(result, "1");
            }
        }

        matcher.appendTail(result);

        return result.toString();
    }

    public Object resolveObject(Object input) {

        if (input instanceof String str) {
            // If the entire value is exactly one placeholder, preserve the original type
            // (e.g. "{{TC_030.foodId}}" → Integer 209, not String "209")
            Matcher m = RUNTIME_PATTERN.matcher(str);
            if (m.matches()) {
                String key = m.group(1).trim();
                Object value = context.resolve(key);
                if (value != null) {
                    TraceLogger.varResolved(key, value);
                    return value;
                }
            }
            return resolveString(str);
        }

        if (input instanceof Map<?, ?> map) {

            Map<String, Object> resolved = new HashMap<>();

            map.forEach((k, v) ->
                    resolved.put(k.toString(), resolveObject(v)));

            return resolved;
        }

        if (input instanceof List<?> list) {

            List<Object> resolved = new ArrayList<>();

            for (Object item : list) {
                resolved.add(resolveObject(item));
            }

            return resolved;
        }

        return input;
    }

    public Map<String, Object> resolveMap(Map<String, ?> input) {

        if (input == null) return null;

        Map<String, Object> resolved = new HashMap<>();

        input.forEach((k, v) ->
                resolved.put(k, resolveObject(v)));

        return resolved;
    }
}