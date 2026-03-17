package com.bytesquire.testsquire.testing;

public class UiStep {
    private String action;     // open, click, type, extract
    private String selector;
    private String value;
    private String url;
    private String extractKey;
	public String getAction() {
		return action;
	}
	public void setAction(String action) {
		this.action = action;
	}
	public String getSelector() {
		return selector;
	}
	public void setSelector(String selector) {
		this.selector = selector;
	}
	public String getValue() {
		return value;
	}
	public void setValue(String value) {
		this.value = value;
	}
	public String getUrl() {
		return url;
	}
	public void setUrl(String url) {
		this.url = url;
	}
	public String getExtractKey() {
		return extractKey;
	}
	public void setExtractKey(String extractKey) {
		this.extractKey = extractKey;
	}

}