package com.bytesquire.testsquire.testing;

public class TestResult {
    private final String testId;
    private final boolean passed;
    private final String errorMessage;

    public TestResult(String testId, boolean passed, String errorMessage) {
        this.testId = testId;
        this.passed = passed;
        this.errorMessage = errorMessage;
    }

    public boolean isPassed() {
        return passed;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public String getTestId() {
        return testId;
    }
}