package com.bytesquire.testsquire.generator;

import com.bytesquire.testsquire.testing.TestCase;

import java.util.*;

public class RequestBodyGenerator {

	/*
    public static Map<String,Object> generateBody(
            Map<String,Object> schema,
            Map<String,Object> allSchemas,
            Map<String,Map<String,Object>> context, Map<String,TestCase> testCasesById,  TestCase currentTestCase) {

        Map<String,Object> body = new LinkedHashMap<>();

        Map<String,Object> properties =
                (Map<String,Object>) schema.get("properties");

        if(properties == null)
            return body;

        for(Map.Entry<String,Object> entry : properties.entrySet()) {

            String field = entry.getKey();
            Map<String,Object> fieldSchema =
                    (Map<String,Object>) entry.getValue();
            Boolean readOnly = (Boolean) fieldSchema.get("readOnly");

            if(Boolean.TRUE.equals(readOnly)) {
                continue;
            }
            //Object dependency = PlaceholderResolver.resolve(field, context, testCasesById);

            Object dependency =  PlaceholderResolver.resolveFromExtract(field, testCasesById);
            
            if(dependency != null) {

                body.put(field, dependency);

            } else {

                body.put(
                        field,
                        TestDataGenerator.generate(
                        		field,
                                fieldSchema,
                                allSchemas,
                                context
                        )
                );
            }
        }

        return body;
    }
    */
	
	public static Map<String,Object> generateBody(
            Map<String,Object> schema,
            Map<String,Object> allSchemas,
            Map<String,Map<String,Object>> context,
            Map<String, TestCase> testCasesById,
            TestCase currentTestCase,
            OperationIntent intent) {

        Map<String,Object> body = new LinkedHashMap<>();

        Map<String,Object> properties =
                (Map<String,Object>) schema.get("properties");

        if(properties == null)
            return body;

        for(Map.Entry<String,Object> entry : properties.entrySet()) {

            String field = entry.getKey();
            Map<String,Object> fieldSchema =
                    (Map<String,Object>) entry.getValue();

            Boolean readOnly = (Boolean) fieldSchema.get("readOnly");

            if(Boolean.TRUE.equals(readOnly)) {
                continue;
            }

            Object dependency = null;

            // Only cross-link scalar fields (string, integer, boolean, number) via
            // resolveFromExtract. Array/object fields must be generated fresh from the
            // swagger schema — their response shape (full DTO with nested details) is
            // incompatible with the request shape (e.g. SetFoodRequest with just foodId).
            if (intent != OperationIntent.CREATE && isScalarField(fieldSchema, allSchemas)) {
                dependency = PlaceholderResolver.resolveFromExtract(field, testCasesById);
            }

            if (dependency != null) {
                body.put(field, dependency);
            } else {
                // For CREATE TCs, derive a resource-specific prefix for unique fields
                // so that e.g. nutritionist registration and user registration don't
                // collide on the same email address within the same test run.
                String fieldLower = field.toLowerCase();
                if (intent == OperationIntent.CREATE && fieldLower.contains("email")) {
                    body.put(field, deriveResourcePrefix(currentTestCase.getTemplateEndpoint()) + "_{{runId}}@test.com");
                } else if (intent == OperationIntent.CREATE && fieldLower.contains("username")) {
                    body.put(field, deriveResourcePrefix(currentTestCase.getTemplateEndpoint()) + "_{{runId}}");
                } else {
                    body.put(field, TestDataGenerator.generate(field, fieldSchema, allSchemas, context));
                }
            }
        }

        return body;
    }

    /**
     * Returns true if the field schema represents a scalar value (string, integer,
     * boolean, number). Array and object fields return false — those must be generated
     * fresh from the swagger schema rather than cross-linked from another TC's response,
     * because response DTOs and request DTOs for the same field often have different shapes.
     */
    private static boolean isScalarField(Map<String,Object> fieldSchema, Map<String,Object> allSchemas) {
        if (fieldSchema == null) return true;
        // Resolve $ref first
        if (fieldSchema.containsKey("$ref")) {
            String ref = (String) fieldSchema.get("$ref");
            String name = ref.substring(ref.lastIndexOf("/") + 1);
            Map<String,Object> resolved = (Map<String,Object>) allSchemas.get(name);
            return isScalarField(resolved, allSchemas);
        }
        String type = (String) fieldSchema.get("type");
        if (type == null) return true; // unknown — allow cross-link
        return "string".equals(type) || "integer".equals(type)
                || "boolean".equals(type) || "number".equals(type);
    }

    /**
     * Derives a short, stable resource prefix from the endpoint template.
     * Used to generate unique email/username values per registration-type TC.
     *
     * Examples:
     *   /api/nutritionist-application/register  → "nutritionist"
     *   /users/register                         → "users"
     *   /api/admin/locations                    → "locations"
     */
    private static String deriveResourcePrefix(String endpoint) {
        if (endpoint == null || endpoint.isBlank()) return "user";
        Set<String> skip = Set.of("api", "admin", "v1", "v2", "v3", "register", "login", "submit", "draft");
        for (String part : endpoint.split("/")) {
            if (part.isBlank() || skip.contains(part.toLowerCase())) continue;
            // Take only the first word of a hyphenated segment: "nutritionist-application" → "nutritionist"
            return part.split("-")[0].toLowerCase();
        }
        return "user";
    }
}