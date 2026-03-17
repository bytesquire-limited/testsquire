package com.bytesquire.testsquire.generator;

import com.bytesquire.testsquire.testing.TestCase;

import java.util.Map;

public class PlaceholderResolver {

	public static String resolve(
	        String field,
	        Map<String,Map<String,Object>> context,
	        Map<String, TestCase> tests) {

	    String fieldLower = field.toLowerCase();

	    // Pass 1: exact field name match
	    for (Map.Entry<String,Map<String,Object>> entry : context.entrySet()) {
	        String testId = entry.getKey();
	        if (entry.getValue().containsKey(field)) {
	            TestCase tc = tests.get(testId);
	            OperationIntent intent = OperationIntentResolver.resolve(tc);
	            if (intent == OperationIntent.CREATE || intent == OperationIntent.UPDATE) {
	                return "{{" + testId + "." + field + "}}";
	            }
	        }
	    }

	    // Pass 2: suffix match — e.g. query param "token" matches extracted field "editToken"
	    // Restricted to linking-style suffixes (id, token, key, code, ref, type) to avoid
	    // false matches like "size" → "servingSize" (a nutrition dimension, not a linking field).
	    if (isLinkingSuffix(fieldLower)) {
	        for (Map.Entry<String,Map<String,Object>> entry : context.entrySet()) {
	            String testId = entry.getKey();
	            for (String contextField : entry.getValue().keySet()) {
	                if (contextField.toLowerCase().endsWith(fieldLower) && !contextField.equalsIgnoreCase(field)) {
	                    TestCase tc = tests.get(testId);
	                    OperationIntent intent = OperationIntentResolver.resolve(tc);
	                    if (intent == OperationIntent.CREATE || intent == OperationIntent.UPDATE) {
	                        return "{{" + testId + "." + contextField + "}}";
	                    }
	                }
	            }
	        }
	    }

	    return null;
	}

	/**
	 * Returns true if the field name is a linking-style suffix that makes sense
	 * to resolve via cross-TC dependency (e.g. "token", "id", "key").
	 * Generic dimension/pagination words like "size", "page", "count" return false.
	 */
	private static boolean isLinkingSuffix(String fieldLower) {
	    return fieldLower.endsWith("id") || fieldLower.endsWith("token")
	            || fieldLower.endsWith("key") || fieldLower.endsWith("code")
	            || fieldLower.endsWith("ref") || fieldLower.endsWith("type");
	}

	public static Object resolveFromExtract(
	        String field,
	        Map<String, TestCase> testCasesById) {

	    for(TestCase tc : testCasesById.values()) {

	        Map<String,String> extract = tc.getExtract();

	        if(extract == null)
	            continue;

	        if(extract.containsKey(field)) {

	            // Only use CREATE/UPDATE test cases as producers.
	            // Auth/query endpoints that happen to extract the same field
	            // (e.g. login returning email) should not be used as data sources.
	            OperationIntent intent = OperationIntentResolver.resolve(tc);
	            if(intent != OperationIntent.CREATE && intent != OperationIntent.UPDATE)
	                continue;

	            return "{{" + tc.getId() + "." + field + "}}";
	        }
	    }

	    return null;
	}
}