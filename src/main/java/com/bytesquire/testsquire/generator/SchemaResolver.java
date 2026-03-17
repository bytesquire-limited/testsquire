package com.bytesquire.testsquire.generator;

import java.util.Map;

public class SchemaResolver {

    public static Map<String,Object> resolve(
            Object schemaObj,
            Map<String,Object> schemas) {

        if(!(schemaObj instanceof Map))
            return null;

        Map<String,Object> schema = (Map<String,Object>) schemaObj;

        if(schema.containsKey("$ref")) {

            String ref = (String) schema.get("$ref");

            String name =
                    ref.substring(ref.lastIndexOf("/") + 1);

            return (Map<String,Object>) schemas.get(name);
        }

        return schema;
    }
    
    public static Map<String,Object> resolveRequestBodySchema(
            Map<String,Object> operation,
            Map<String,Object> schemas) {

        if(operation == null)
            return null;

        Map<String,Object> requestBody =
                (Map<String,Object>) operation.get("requestBody");

        if(requestBody == null)
            return null;

        Map<String,Object> content =
                (Map<String,Object>) requestBody.get("content");

        if(content == null)
            return null;

        Map<String,Object> json =
                (Map<String,Object>) content.get("application/json");

        if(json == null)
            return null;

        Object schemaObj = json.get("schema");

        return SchemaResolver.resolve(schemaObj, schemas);
    }
}