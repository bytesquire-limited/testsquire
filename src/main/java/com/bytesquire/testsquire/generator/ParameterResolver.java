package com.bytesquire.testsquire.generator;

import com.bytesquire.testsquire.testing.TestCase;

import java.util.*;

public class ParameterResolver {

    public static Map<String,String> resolveQueryParams(
            List<Object> parameters,
            Map<String,Map<String,Object>> context,
            Map<String, TestCase> testCases) {

        Map<String,String> queryParams = new LinkedHashMap<>();

        for(Object paramObj : parameters) {

            Map<String,Object> param =
                    (Map<String,Object>) paramObj;

            String name = (String) param.get("name");
            String in = (String) param.get("in");

            if(!"query".equals(in))
                continue;

            String dependency =
                    PlaceholderResolver.resolve(name, context, testCases);

            if (dependency != null) {
                queryParams.put(name, dependency);
            } else {
                // No producer found yet — store the example value so DependencyPlanner
                // can link it in Pass 2 after all producers are known.
                Object example = ((Map<?,?>) param).get("example");
                if (example != null) {
                    queryParams.put(name, String.valueOf(example));
                }
            }
        }

        return queryParams;
    }
}