package com.bytesquire.testsquire.testing.schema;

import com.bytesquire.testsquire.logging.TraceLogger;
import java.util.HashMap;
import java.util.Map;

public class SchemaContext {

    private static final Map<String, Object> examples = new HashMap<>();
    private static final Map<String, Boolean> nullableFields = new HashMap<>();

    public static void registerNullable(String field, boolean nullable) {
        nullableFields.put(field, nullable);
    }

    public static boolean isNullable(String field) {
        return nullableFields.getOrDefault(field, false);
    }
    
    public static void registerExample(String field, Object value) {
        examples.put(field, value);
    }

    public static Object getExample(String field) {
        return examples.get(field);
    }

    public static boolean hasExample(String field) {
        return examples.containsKey(field);
    }

    public static void debugPrint() {
        TraceLogger.section(TraceLogger.Channel.SCHEMA, "Loaded Schema Examples");
        examples.forEach((k, v) ->
                TraceLogger.schema(String.format("  %-40s  →  %s", k, v)));
    }
}