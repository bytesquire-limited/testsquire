package com.bytesquire.testsquire.generator;

import java.util.*;

public class PathResolver {

    public static String resolve(
            String endpoint,
            Map<String,Object> pathValues) {

        for(Map.Entry<String,Object> entry : pathValues.entrySet()) {

            endpoint =
                    endpoint.replace(
                            "{"+entry.getKey()+"}",
                            entry.getValue().toString()
                    );
        }

        return endpoint;
    }
}