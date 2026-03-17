package com.bytesquire.testsquire.testing;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class TestCase {
    // Core test identification
    private String id;
    private String name;
    private String description;
    
    // HTTP request details
    private String endpoint;
    private String templateEndpoint; // original swagger path template, e.g. /api/admin/locations/{id}
    private String method;
    private Map<String, String> headers = new HashMap<>();
    private Map<String, String> queryParams = new HashMap<>();
    private Map<String, Object> body = new HashMap<>();
    
    // Response validation
    private int expectedStatus;
    private Map<String, Object> expectedResponse = new HashMap<>();
    private Map<String, String> assertions = new HashMap<>();
    
    // Test metadata for Allure reporting
    private String epic;          // ← NEW: "Authentication", "Meals", etc.
    private String feature;       // ← NEW: "Auth API", "Meal API"
    private String story;         // ← NEW: Optional user story
    private String severity;      // ← NEW: "CRITICAL", "NORMAL", "MINOR", "TRIVIAL"
    
    // Test control
    private boolean enabled = true;
    private List<String> tags = new ArrayList<>();
    private List<String> dependsOn = new ArrayList<>();
    private String notes;
    private Map<String, String> extract;

    private List<UiStep> uiSteps;

    // Roles required to call this endpoint (parsed from swagger security scopes)
    // e.g. ["ROLE_ADMIN", "ROLE_USER"]
    private List<String> requiredRoles = new ArrayList<>();
    
    public Map<String, String> getExtract() {
        return extract;
    }

    public void setExtract(Map<String, String> extract) {
        this.extract = extract;
    }
    
    public String getId() {
		return id;
	}

	public void setId(String id) {
		this.id = id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public String getEndpoint() {
		return endpoint;
	}

	public void setEndpoint(String endpoint) {
		this.endpoint = endpoint;
	}

	public String getTemplateEndpoint() {
		return templateEndpoint;
	}

	public void setTemplateEndpoint(String templateEndpoint) {
		this.templateEndpoint = templateEndpoint;
	}

	public String getMethod() {
		return method;
	}

	public void setMethod(String method) {
		this.method = method;
	}

	public Map<String, String> getHeaders() {
		return headers;
	}

	public void setHeaders(Map<String, String> headers) {
		this.headers = headers;
	}

	public Map<String, String> getQueryParams() {
		return queryParams;
	}

	public void setQueryParams(Map<String, String> queryParams) {
		this.queryParams = queryParams;
	}

	public Map<String, Object> getBody() {
		return body;
	}

	public void setBody(Map<String, Object> body) {
		this.body = body;
	}

	public int getExpectedStatus() {
		return expectedStatus;
	}

	public void setExpectedStatus(int expectedStatus) {
		this.expectedStatus = expectedStatus;
	}

	public Map<String, Object> getExpectedResponse() {
		return expectedResponse;
	}

	public void setExpectedResponse(Map<String, Object> expectedResponse) {
		this.expectedResponse = expectedResponse;
	}

	public Map<String, String> getAssertions() {
		return assertions;
	}

	public void setAssertions(Map<String, String> assertions) {
		this.assertions = assertions;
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

	public String getStory() {
		return story;
	}

	public void setStory(String story) {
		this.story = story;
	}

	public String getSeverity() {
		return severity;
	}

	public void setSeverity(String severity) {
		this.severity = severity;
	}

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public List<String> getTags() {
		return tags;
	}

	public void setTags(List<String> tags) {
		this.tags = tags;
	}

	public List<String> getDependsOn() {
		return dependsOn;
	}

	public void setDependsOn(List<String> dependsOn) {
		this.dependsOn = dependsOn;
	}

	public String getNotes() {
		return notes;
	}

	public void setNotes(String notes) {
		this.notes = notes;
	}

	@Override
    public String toString() {
        return id + " - " + name;
    }

	public List<UiStep> getUiSteps() {
		return uiSteps;
	}

	public void setUiSteps(List<UiStep> uiSteps) {
		this.uiSteps = uiSteps;
	}

	public List<String> getRequiredRoles() {
		return requiredRoles;
	}

	public void setRequiredRoles(List<String> requiredRoles) {
		this.requiredRoles = requiredRoles;
	}
}