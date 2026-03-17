package com.bytesquire.testsquire.generator;

import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Paths;

public class SwaggerFetcher {

    public static void download(String swaggerUrl, String outputFile) {

        try (InputStream in = new URL(swaggerUrl).openStream()) {

            Files.copy(in, Paths.get(outputFile),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);

            System.out.println("Swagger downloaded to: " + outputFile);

        } catch (Exception e) {

            throw new RuntimeException("Failed to download swagger", e);
        }
    }
}