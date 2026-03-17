package com.bytesquire.testsquire.testing;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class TestSuite {
    private SuiteMetadata suite;
    private List<TestCase> testCases = new ArrayList<>();
    
    public SuiteMetadata getSuite() {
		return suite;
	}

	public void setSuite(SuiteMetadata suite) {
		this.suite = suite;
	}

	public List<TestCase> getTestCases() {
		return testCases;
	}

	public void setTestCases(List<TestCase> testCases) {
		this.testCases = testCases;
	}

	@Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SuiteMetadata {
        private String name;
        private String epic;
        private String feature;
        private String description;
        private String baseEndpoint;
        private List<String> tags = new ArrayList<>();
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
		public String getBaseEndpoint() {
			return baseEndpoint;
		}
		public void setBaseEndpoint(String baseEndpoint) {
			this.baseEndpoint = baseEndpoint;
		}
		public List<String> getTags() {
			return tags;
		}
		public void setTags(List<String> tags) {
			this.tags = tags;
		}
    }
}