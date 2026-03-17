package com.bytesquire.testsquire.generator;

import com.bytesquire.testsquire.testing.TestCase;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class OperationIntentResolver {

    /**
     * Runtime intent detection from a TestCase (used by DependencyPlanner / PlaceholderResolver).
     * Keyword-based only — schema is not available at runtime.
     */
	public static OperationIntent resolve(TestCase tc) {
	    return resolveFromKeywords(tc.getEndpoint(), tc.getMethod());
	}

    /**
     * Generation-time intent detection using both schema shape and endpoint keywords.
     *
     * Priority:
     *  1. Auth endpoints (login/auth/signin/token) → UNKNOWN
     *  2. Response introduces new xxxId fields absent from request body → CREATE
     *  3. Request body carries xxxId fields AND no new response IDs → UPDATE
     *  4. Endpoint keyword fallback (add/create/register, update/edit/modify)
     *  5. HTTP method default
     */
    public static OperationIntent resolveFromSchema(
            String endpoint,
            String method,
            Set<String> requestBodyIdFields,
            Set<String> responseIdFields) {

        String ep = endpoint.toLowerCase();
        String m  = method.toUpperCase();

        // 1. Auth / token endpoints are never resource creators
        if (ep.contains("login") || ep.contains("auth")
                || ep.contains("signin") || ep.contains("token")) {
            return OperationIntent.UNKNOWN;
        }

        // 2. Response introduces IDs not present in request body → new resource created
        //    Only applies to mutation methods (POST/PUT/PATCH); GET/DELETE never create.
        if ("POST".equals(m) || "PUT".equals(m) || "PATCH".equals(m)) {
            if (!responseIdFields.isEmpty()) {
                Set<String> newIds = new LinkedHashSet<>(responseIdFields);
                newIds.removeAll(requestBodyIdFields);
                if (!newIds.isEmpty()) return OperationIntent.CREATE;
            }
        }

        // 3. Explicit create keywords override schema shape — e.g. POST /food/add_food
        //    has foodId in its request body, but "add" clearly signals creation.
        if (ep.contains("add") || ep.contains("create") || ep.contains("register")) {
            return OperationIntent.CREATE;
        }

        // 4. Request body already carries an ID → mutating an existing resource
        if (!requestBodyIdFields.isEmpty()) return OperationIntent.UPDATE;

        // 5. Keyword fallback
        return resolveFromKeywords(endpoint, method);
    }

    /**
     * Extract field names ending in "Id" from a schema properties map.
     */
    public static Set<String> extractIdFields(Map<String, Object> properties) {
        if (properties == null) return Collections.emptySet();
        Set<String> ids = new LinkedHashSet<>();
        for (String field : properties.keySet()) {
            if (field.endsWith("Id")) ids.add(field);
        }
        return ids;
    }

    /**
     * Extract path variable names ending in "Id" from a URL path template.
     * e.g. "/users/update_user/{userId}" → {"userId"}
     */
    public static Set<String> extractPathVarIdFields(String path) {
        if (path == null) return Collections.emptySet();
        Set<String> ids = new LinkedHashSet<>();
        Matcher m = PATH_VAR.matcher(path);
        while (m.find()) {
            String var = m.group(1);
            if (var.endsWith("Id")) ids.add(var);
        }
        return ids;
    }

    private static final Pattern PATH_VAR = Pattern.compile("\\{([^}]+)\\}");

    // -------------------------------------------------------------------------

    private static OperationIntent resolveFromKeywords(String endpoint, String method) {

        String ep = endpoint == null ? "" : endpoint.toLowerCase();
        String m  = method  == null ? "" : method.toUpperCase();

        if (ep.contains("login") || ep.contains("auth")
                || ep.contains("signin") || ep.contains("token")) {
            return OperationIntent.UNKNOWN;
        }
        if (ep.contains("add") || ep.contains("create") || ep.contains("register")) {
            return OperationIntent.CREATE;
        }
        if (ep.contains("update") || ep.contains("edit") || ep.contains("modify")) {
            return OperationIntent.UPDATE;
        }
        if ("POST".equals(m))                         return OperationIntent.CREATE;
        if ("PUT".equals(m) || "PATCH".equals(m))     return OperationIntent.UPDATE;
        if ("GET".equals(m))                          return OperationIntent.READ;
        if ("DELETE".equals(m))                       return OperationIntent.DELETE;
        return OperationIntent.UNKNOWN;
    }
}