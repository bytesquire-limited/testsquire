package com.bytesquire.testsquire.testing.core;

import com.bytesquire.testsquire.testing.TestCase;

import java.util.HashMap;
import java.util.Map;

public class ContextEntry {

    private TestCase testCase;
    private Map<String,Object> extractedFields = new HashMap<>();

    public ContextEntry(TestCase tc) {
        this.testCase = tc;
    }

    public TestCase getTestCase() {
        return testCase;
    }

    public Map<String,Object> getFields() {
        return extractedFields;
    }
}