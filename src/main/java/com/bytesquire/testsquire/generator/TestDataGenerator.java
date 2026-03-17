package com.bytesquire.testsquire.generator;

import java.util.*;

public class TestDataGenerator {

	public static Object generate(
	        String fieldName,
	        Map<String,Object> schema,
	        Map<String,Object> allSchemas,
	        Map<String,Map<String,Object>> context) {

	    if(schema == null) return "<value>";

	    /*
	     * resolve $ref first
	     */
	    if(schema.containsKey("$ref")) {

	        String ref = (String) schema.get("$ref");

	        String name = ref.substring(ref.lastIndexOf("/") + 1);

	        Map<String,Object> resolved =
	                (Map<String,Object>) allSchemas.get(name);

	        return generate(fieldName, resolved, allSchemas, context);
	    }

	    String type = (String) schema.get("type");

	    /*
	     * ARRAY — handled before example/unique so that a field with type:array
	     * always produces a List even when the swagger schema has an inline example
	     * that is a single object rather than an array.
	     */
	    if("array".equals(type)) {

	        Map<String,Object> items =
	                (Map<String,Object>) schema.get("items");

	        Object element =
	                generate(fieldName, items, allSchemas, context);

	        return List.of(element);
	    }

	    /*
	     * Unique field handling
	     */
	    if(isUnique(schema)) {
	        return fieldName + "_{{runId}}";
	    }

	    /*
	     * Use OpenAPI example if provided
	     */
	    Object example = schema.get("example");
	    if(example != null) {
	        return example;
	    }

	    /*
	     * Use enum value if present
	     */
	    Object enumValues = schema.get("enum");
	    if(enumValues instanceof List<?> list && !list.isEmpty()) {
	        return list.get(0);
	    }

	    /*
	     * STRING
	     */
	    if("string".equals(type)) {

	        if(fieldName != null) {

	            String f = fieldName.toLowerCase();

	            if(f.contains("email"))
	                return "user_{{runId}}@test.com";

	            if(f.contains("username"))
	                return "user_{{runId}}";
	        }

	        return "test";
	    }

	    /*
	     * INTEGER
	     */
	    if("integer".equals(type)) return 1;

	    /*
	     * BOOLEAN
	     */
	    if("boolean".equals(type)) return true;

	    /*
	     * NUMBER
	     */
	    if("number".equals(type)) return 1.0;

	    /*
	     * OBJECT
	     */
	    if("object".equals(type) || schema.containsKey("properties")) {

	        Map<String,Object> properties =
	                (Map<String,Object>) schema.get("properties");

	        Map<String,Object> obj = new LinkedHashMap<>();

	        if(properties != null) {

	            for(Map.Entry<String,Object> entry : properties.entrySet()) {

	                String field = entry.getKey();

	                Object dependency =
	                        resolvePlaceholder(field, context);

	                if(dependency != null) {

	                    obj.put(field, dependency);

	                } else {

	                    obj.put(
	                            field,
	                            generate(
	                                    field,
	                                    (Map<String,Object>) entry.getValue(),
	                                    allSchemas,
	                                    context
	                            )
	                    );
	                }
	            }
	        }

	        return obj;
	    }

	    return "<value>";
	}

    /*
     * Detect x-unique flag from OpenAPI schema
     */
    private static boolean isUnique(Map<String,Object> schema) {

        if(schema == null) return false;

        Object unique = schema.get("x-unique");

        if(unique == null) return false;

        if(unique instanceof Boolean)
            return (Boolean) unique;

        if(unique instanceof String)
            return "true".equalsIgnoreCase((String) unique);

        if(unique instanceof Map) {

            Object value = ((Map<?,?>) unique).get("value");

            if(value != null)
                return "true".equalsIgnoreCase(value.toString());
        }

        return false;
    }

    private static Object resolvePlaceholder(
            String field,
            Map<String,Map<String,Object>> context) {

        for(Map.Entry<String,Map<String,Object>> entry : context.entrySet()) {

            if(entry.getValue() != null &&
               entry.getValue().containsKey(field)) {

                return "{{" + entry.getKey() + "." + field + "}}";
            }
        }

        return null;
    }
}
