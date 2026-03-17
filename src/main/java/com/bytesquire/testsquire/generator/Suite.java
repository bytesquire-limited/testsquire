package com.bytesquire.testsquire.generator;

import com.bytesquire.testsquire.testing.TestCase;

import java.util.List;

public class Suite {

    private SuiteMeta suite;
    private List<TestCase> testCases;

    public SuiteMeta getSuite() {
        return suite;
    }

    public void setSuite(SuiteMeta suite) {
        this.suite = suite;
    }

    public List<TestCase> getTestCases() {
        return testCases;
    }

    public void setTestCases(List<TestCase> testCases) {
        this.testCases = testCases;
    }

    public static class SuiteMeta {

        private String name;
        private String epic;
        private String feature;
        private String description;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getEpic() {
            return epic;
        }

        public void setEpic(String epic) {
            this.epic = epic;
        }

        public String getFeature() {
            return feature;
        }

        public void setFeature(String feature) {
            this.feature = feature;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }
    }
}