package com.bytesquire.testsquire.testing;

import java.util.Map;

import com.bytesquire.testsquire.testing.core.ExecutionContext;
import org.junit.jupiter.api.BeforeAll;

import io.qameta.allure.restassured.AllureRestAssured;
import io.restassured.RestAssured;
import io.restassured.config.LogConfig;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

public abstract class ApiTestRunner {

    protected static String BASE_URL;
    protected static String ENVIRONMENT;
    protected static ExecutionContext context = new ExecutionContext();

    @BeforeAll
    public static void setupRestAssured() {
        ENVIRONMENT = System.getProperty("test.env", "local");
        String runId = String.valueOf(System.currentTimeMillis());
        context.putGlobal("runId", runId);

        if ("prod".equals(ENVIRONMENT) || "staging".equals(ENVIRONMENT)) {
            BASE_URL = System.getProperty("api.base.url");
            if (BASE_URL == null || BASE_URL.isBlank()) {
                throw new IllegalStateException(
                    "api.base.url system property is required for environment: " + ENVIRONMENT +
                    "\nUsage: -Dapi.base.url=https://your-api.example.com");
            }
        } else {
            int port = Integer.parseInt(System.getProperty("server.port", "8080"));
            BASE_URL = System.getProperty("api.base.url", "http://localhost:" + port);
        }

        System.out.println("🌐 Base URL: " + BASE_URL);
    }

    protected RequestSpecification baseRequest() {
        return RestAssured
            .given()
            .baseUri(BASE_URL)
            .filter(new AllureRestAssured())
            .config(RestAssured.config()
                .logConfig(LogConfig.logConfig()
                    .enableLoggingOfRequestAndResponseIfValidationFails()));
    }

    protected Response executeRequest(
            String method,
            String endpoint,
            Map<String, Object> headers,
            Object body,
            Map<String, Object> queryParams
    ) {
        RequestSpecification request = baseRequest();

        if (headers != null) request.headers(headers);
        if (queryParams != null) request.queryParams(queryParams);
        if (body != null) request.body(body);

        return switch (method.toUpperCase()) {
            case "GET" -> request.get(endpoint);
            case "POST" -> request.post(endpoint);
            case "PUT" -> request.put(endpoint);
            case "DELETE" -> request.delete(endpoint);
            default -> throw new RuntimeException("Unsupported method: " + method);
        };
    }
    protected void logTestStart(TestCase testCase) {
        System.out.println("\n🧪 Running Test: " + testCase.getId() + " - " + testCase.getName());
    }

    protected void logRequest(String method, String endpoint) {
        System.out.println("📤 Executing: " + method + " " + endpoint);
    }
}