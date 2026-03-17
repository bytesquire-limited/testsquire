package com.bytesquire.testsquire.testing;

import io.restassured.response.Response;

import org.json.JSONException;
import org.json.JSONObject;

import static org.junit.jupiter.api.Assertions.*;

public class ResponseValidator {
    
    /**
     * Validate response structure matches expected schema
     */
    public static void validateSchema(Response response, String schemaPath) {
        // JSON Schema validation
        response.then().assertThat()
            .body(io.restassured.module.jsv.JsonSchemaValidator
                .matchesJsonSchemaInClasspath("schemas/" + schemaPath));
    }
    
    /**
     * Validate response contains required fields
     * @throws JSONException 
     */
    public static void validateRequiredFields(Response response, String... fields) throws JSONException {
        JSONObject json = new JSONObject(response.getBody().asString());
        for (String field : fields) {
            assertTrue(json.has(field), "Response missing required field: " + field);
        }
    }
    
    /**
     * Validate response time
     */
    public static void validateResponseTime(Response response, long maxMillis) {
        long responseTime = response.getTime();
        assertTrue(responseTime < maxMillis, 
            String.format("Response time %dms exceeded max %dms", responseTime, maxMillis));
    }
    
    /**
     * Validate pagination structure
     * @throws JSONException 
     */
    public static void validatePagination(Response response) throws JSONException {
        validateRequiredFields(response, "content", "totalElements", "totalPages", "number", "size");
    }
    
    /**
     * Extract and save value from response for later tests
     */
    public static String extractValue(Response response, String jsonPath) {
        return response.jsonPath().getString(jsonPath);
    }
}
