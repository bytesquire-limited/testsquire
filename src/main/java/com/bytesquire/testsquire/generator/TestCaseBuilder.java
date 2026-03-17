package com.bytesquire.testsquire.generator;

import com.bytesquire.testsquire.logging.TraceLogger;
import com.bytesquire.testsquire.testing.TestCase;

import java.util.*;
import java.util.Set;

public class TestCaseBuilder {

    private static int testCaseCounter = 1;
    private static final String PREFIX = "TC_";
    private static final Set<String> SKIP_EXTRACT_FIELDS =
            Set.of("password","passwordHash");
    
    public static TestCase build(
            String path,
            String method,
            Map<String,Object> details,
            Map<String,Object> schemas,
            Map<String,Object> responsesMap,
            Map<String,Map<String,Object>> context,
            Map<String,TestCase> testCasesById,
            Set<String> claimedExtractFields) {

        TestCase tc = new TestCase();

        /*
         * BASIC METADATA
         */
        tc.setId(String.format("%s%03d", PREFIX, testCaseCounter++));
        tc.setName((String) details.getOrDefault("summary", path + " " + method));
        tc.setDescription((String) details.getOrDefault("description", ""));
        tc.setSeverity("NORMAL");
        tc.setMethod(method.toUpperCase());

        Map<String,Object> body = new LinkedHashMap<>();
        Map<String,String> queryParams = new LinkedHashMap<>();
        Map<String,String> extract = new LinkedHashMap<>();
        Map<String,Object> expectedResponse = new LinkedHashMap<>();

        Set<String> dependsOn = new LinkedHashSet<>();

        tc.setHeaders(new HashMap<>());

        String endpoint = path;

        /*
         * PARAMETERS
         */
        if(details.containsKey("parameters")) {

            List<Object> parameters =
                    (List<Object>) details.get("parameters");

            queryParams = ParameterResolver.resolveQueryParams(
                    parameters,
                    context,
                    testCasesById
            );

            for (String value : queryParams.values()) {
                // Only treat as a dependency if it's an actual placeholder
                if (value != null && value.startsWith("{{TC_")) {
                    dependsOn.add(
                            value.replace("{{", "").split("\\.")[0]
                    );
                }
            }
        }

        tc.setQueryParams(queryParams);

        /*
         * PATH VARIABLES
         */
        tc.setTemplateEndpoint(path); // preserve original swagger template before any resolution
        endpoint = PathResolver.resolve(endpoint, new HashMap<>());

        tc.setEndpoint(endpoint);

        /*
         * RESOLVE SCHEMAS UPFRONT — needed for schema-based intent detection
         */
        Map<String,Object> requestBodySchema = SchemaResolver.resolveRequestBodySchema(details, schemas);
        Map<String,Object> requestBodyProps  = requestBodySchema != null
                ? (Map<String,Object>) requestBodySchema.get("properties") : null;

        Map<String,Object> responseSchema = null;
        if (details.containsKey("responses")) {
            Map<String,Object> responses = (Map<String,Object>) details.get("responses");
            Object response = responses.getOrDefault("200", responses.values().iterator().next());
            if (response instanceof Map) {
                Map<String,Object> content = (Map<String,Object>) ((Map<?,?>) response).get("content");
                if (content != null) {
                    Map<String,Object> media = (Map<String,Object>) content.values().iterator().next();
                    responseSchema = SchemaResolver.resolve(media.get("schema"), schemas);
                }
            }
        }
        Map<String,Object> responseProps = responseSchema != null
                ? (Map<String,Object>) responseSchema.get("properties") : null;

        /*
         * DETERMINE INTENT FROM SCHEMA SHAPE + ENDPOINT KEYWORDS
         * Include {xxxId} path variables as "consumed" IDs (same as body xxxId fields).
         */
        Set<String> pathVarIdFields = OperationIntentResolver.extractPathVarIdFields(path);
        Set<String> reqIdFields = new LinkedHashSet<>(OperationIntentResolver.extractIdFields(requestBodyProps));
        reqIdFields.addAll(pathVarIdFields);
        Set<String> respIdFields = OperationIntentResolver.extractIdFields(responseProps);
        OperationIntent intent   = OperationIntentResolver.resolveFromSchema(endpoint, method, reqIdFields, respIdFields);

        /*
         * REQUEST BODY
         */
        if (requestBodySchema != null) {
            body = RequestBodyGenerator.generateBody(
                    requestBodySchema,
                    schemas,
                    context,
                    testCasesById,
                    tc,
                    intent
            );
            TraceLogger.schemaFields(tc.getId(), method.toUpperCase(), path, requestBodyProps, body);
        }

        tc.setBody(body);

        /*
         * RESPONSE PARSING
         * expectedResponse → validate every field from the response schema
         * extract          → only claim fields not yet owned by an earlier test case
         */
        if (responseProps != null) {
            Map<String,Object> parsed = ResponseParser.parseExpectedResponse(responseSchema);

            for (Map.Entry<String,Object> entry : parsed.entrySet()) {

                String field = entry.getKey();

                if (SKIP_EXTRACT_FIELDS.contains(field)) continue;

                // Always assert the field exists in the response
                expectedResponse.put(field, entry.getValue());

                // For xxxId fields: only CREATE-intent TCs may claim them for extraction,
                // AND only if the ID is not a path variable this TC consumes.
                // e.g. POST /meal-pools/{mealPoolId}/combinations returns mealPoolId in its
                // response, but mealPoolId is a path variable it *consumes* — TC_046
                // (POST /meal-pools) is the real creator and must be able to claim it.
                // Body *Id fields are NOT excluded: a creator may carry its own primary ID
                // in the request body (e.g. POST /user-weekly-plan/full/create with weeklyMealPlanId).
                boolean isIdField = field.endsWith("Id");
                boolean canClaim  = !isIdField || (intent == OperationIntent.CREATE && !pathVarIdFields.contains(field));

                if (canClaim && !claimedExtractFields.contains(field)) {
                    extract.put(field, "$." + field);
                    claimedExtractFields.add(field);
                }
            }
        }

        tc.setExpectedStatus(200);
        tc.setExpectedResponse(expectedResponse);
        tc.setExtract(extract);
        tc.setDependsOn(new ArrayList<>(dependsOn));

        TraceLogger.responseFields(tc.getId(), expectedResponse, extract);

        return tc;
    }
}