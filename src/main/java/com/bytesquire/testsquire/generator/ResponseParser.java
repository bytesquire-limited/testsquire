package com.bytesquire.testsquire.generator;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ResponseParser {

	public static Map<String, Object> parseExpectedResponse(Map<String, Object> schema) {

	    Map<String, Object> expected = new LinkedHashMap<>();

	    Map<String, Object> properties =
	            (Map<String, Object>) schema.get("properties");

	    List<String> required =
	            (List<String>) schema.get("required");

	    if (properties == null)
	        return expected;

	    for (String field : properties.keySet()) {

	        boolean isRequired =
	                required != null && required.contains(field);

	        if (!isRequired) {
	            expected.put(field, "<nullable>");
	        } else {
	            expected.put(field, "<exists>");
	        }
	    }

	    return expected;
	}
}