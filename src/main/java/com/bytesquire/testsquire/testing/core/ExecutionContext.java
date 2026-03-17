package com.bytesquire.testsquire.testing.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ExecutionContext {

	// testId → (key → value)
	private final Map<String, Map<String, Object>> store = new HashMap<>();
	private final Map<String, Object> globals = new HashMap<>();
	private final List<String> failedTests = new ArrayList<>();

	public Set<String> getAllTestIds() {
		return store.keySet();
	}

	public Map<String, Object> getAll(String testId) {
		return store.getOrDefault(testId, Collections.emptyMap());
	}

	public void markFailed(String testId) {
		failedTests.add(testId);
	}

	public List<String> getFailedTests() {
		return failedTests;
	}

	public void putGlobal(String key, Object value) {
		globals.put(key, value);
	}

	public Object getGlobal(String key) {
		return globals.get(key);
	}

	public void put(String testId, String key, Object value) {
		store.computeIfAbsent(testId, k -> new HashMap<>()).put(key, value);
	}

	public Object get(String testId, String key) {
		if (!store.containsKey(testId)) {
			throw new RuntimeException("No data found for testId: " + testId);
		}
		return store.get(testId).get(key);
	}

	public Object resolve(String expression) {

		// 1. Global variable (no dot)
		if (!expression.contains(".")) {
			if (!globals.containsKey(expression)) {
				throw new RuntimeException("Global variable not found: " + expression);
			}
			return globals.get(expression);
		}

		// 2. Test-scoped variable (TEST_ID.key)
		String[] parts = expression.split("\\.", 2);

		if (parts.length != 2) {
			throw new RuntimeException("Invalid reference: " + expression);
		}

		String testId = parts[0];
		String key = parts[1];

		return get(testId, key);
	}

	public boolean contains(String testId, String key) {
		return store.containsKey(testId) && store.get(testId).containsKey(key);
	}

	public void debugPrint() {
		System.out.println("🧠 ExecutionContext:");
		store.forEach((testId, data) -> {
			System.out.println("  " + testId + " → " + data);
		});
	}
}