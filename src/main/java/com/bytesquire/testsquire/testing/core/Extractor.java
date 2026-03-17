package com.bytesquire.testsquire.testing.core;

import com.bytesquire.testsquire.logging.TraceLogger;
import io.restassured.response.Response;

import java.util.Map;

public class Extractor {

    private final ExecutionContext context;

    public Extractor(ExecutionContext context) {
        this.context = context;
    }

    public void extract(String testId, Response response, Map<String, String> extractMap) {

        if (extractMap == null || extractMap.isEmpty()) return;

        for (Map.Entry<String, String> entry : extractMap.entrySet()) {

            String key = entry.getKey();
            String path = entry.getValue();

            try {
                Object value = response.jsonPath().get(path.replace("$.", ""));

                if (value != null) {
                    context.put(testId, key, value);
                    TraceLogger.extracted(testId, key, value);
                } else {
                    TraceLogger.extractionWarning(key, "null — skipping");
                }

            } catch (Exception e) {
                TraceLogger.extractionWarning(key, e.getMessage());
                throw new RuntimeException("Extraction failed for " + testId + "." + key + " using path: " + path);
            }
        }
    }
}