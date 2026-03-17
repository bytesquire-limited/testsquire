package com.bytesquire.testsquire.testing.schema;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.util.Iterator;

public class SwaggerSchemaLoader {

    public static void loadExamples(String swaggerPath) {

        try {

            ObjectMapper mapper = new ObjectMapper();
            JsonNode root = mapper.readTree(new File(swaggerPath));

            JsonNode schemas = root
                    .path("components")
                    .path("schemas");

            Iterator<String> schemaNames = schemas.fieldNames();

            while (schemaNames.hasNext()) {

                String schemaName = schemaNames.next();
                JsonNode schema = schemas.get(schemaName);

                JsonNode props = schema.path("properties");

                Iterator<String> fields = props.fieldNames();

                while (fields.hasNext()) {

                    String field = fields.next();
                    JsonNode prop = props.get(field);

                    if (prop.has("example")) {

                        Object example =
                                prop.get("example").asText();

                        SchemaContext.registerExample(field, example);
                    }
                    if (prop.has("nullable")) {

                        boolean isNullable =
                                prop.get("nullable").asBoolean();

                        SchemaContext.registerNullable(field, isNullable);
                    }
                }
            }

            SchemaContext.debugPrint();

        } catch (Exception e) {
            throw new RuntimeException("Failed to load swagger schema", e);
        }
    }
}