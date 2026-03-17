package com.bytesquire.testsquire.generator;

import com.bytesquire.testsquire.logging.TraceLogger;
import com.bytesquire.testsquire.testing.TestCase;

import java.util.*;

public class TestExecutionPlanner {

    public static List<TestCase> sort(List<TestCase> testCases) {
    	breakMutualDependencies(testCases);
    	removeInvalidPlaceholders(testCases);

        // Snapshot of dependency graph after cleanup
        TraceLogger.depGraph(testCases, "Dependency Graph — After Cycle Breaks & Placeholder Cleanup");

        Map<String, TestCase> idToTest = new HashMap<>();
        Map<String, Integer> indegree = new HashMap<>();
        Map<String, List<String>> graph = new HashMap<>();

        for (TestCase tc : testCases) {

            idToTest.put(tc.getId(), tc);

            indegree.put(tc.getId(), 0);

            graph.put(tc.getId(), new ArrayList<>());
        }

        /*
         * Build graph
         */

        for (TestCase tc : testCases) {

            if (tc.getDependsOn() == null) continue;

            for (String dep : tc.getDependsOn()) {

            	if (graph.containsKey(dep)) {
            	    graph.get(dep).add(tc.getId());
            	}

                indegree.put(tc.getId(), indegree.get(tc.getId()) + 1);
            }
        }

        /*
         * Queue of nodes with no dependencies
         */

        PriorityQueue<String> queue =
        	    new PriorityQueue<>((a, b) -> {

        	        TestCase ta = idToTest.get(a);
        	        TestCase tb = idToTest.get(b);

        	        int pa = lifecyclePriority(ta);
        	        int pb = lifecyclePriority(tb);

        	        if (pa != pb)
        	            return Integer.compare(pa, pb);

        	        return a.compareTo(b);
        	    });

        for (String id : indegree.keySet()) {

            if (indegree.get(id) == 0) {

                queue.add(id);
            }
        }

        List<TestCase> sorted = new ArrayList<>();

        /*
         * Topological sort
         */

        while (!queue.isEmpty()) {

            String id = queue.poll();

            sorted.add(idToTest.get(id));

            for (String neighbor : graph.get(id)) {

                indegree.put(neighbor, indegree.get(neighbor) - 1);

                if (indegree.get(neighbor) == 0) {

                    queue.add(neighbor);
                }
            }
        }

        /*
         * Safety check for circular dependency
         */

        if (sorted.size() != testCases.size()) {

            TraceLogger.section(TraceLogger.Channel.PLANNING, "Circular Dependency Detected");

            String[] headers = { "ID", "METHOD", "ENDPOINT", "DEPENDS ON" };
            List<String[]> rows = new ArrayList<>();
            for (String id : indegree.keySet()) {
                if (indegree.get(id) > 0) {
                    TestCase tc = idToTest.get(id);
                    rows.add(new String[]{
                        id, tc.getMethod(), tc.getEndpoint(),
                        tc.getDependsOn() == null ? "—" : String.join(", ", tc.getDependsOn())
                    });
                }
            }
            TraceLogger.renderTable(TraceLogger.Channel.PLANNING, headers, rows);
            TraceLogger.close();

            throw new RuntimeException("Circular dependency detected in test cases — see logs/execution_plan.log");
        }

        // Final planned execution order
        TraceLogger.executionPlan(sorted);

        return sorted;
    }

    private static int lifecyclePriority(TestCase tc) {

        String endpoint = tc.getEndpoint().toLowerCase();
        String method = tc.getMethod();

        // 1 — register always first
        if(endpoint.contains("register"))
            return 1;

        // 2 — login second
        if(endpoint.contains("login"))
            return 2;

        // 3 — other POST (authenticated create)
        if(method.equals("POST"))
            return 3;

        // 4 — reads
        if(method.equals("GET"))
            return 4;

        // 5 — updates
        if(method.equals("PUT") || method.equals("PATCH"))
            return 5;

        // 6 — deletes
        if(method.equals("DELETE"))
            return 6;

        return 7;
    }

    private static void breakMutualDependencies(List<TestCase> testCases) {

        Map<String, TestCase> map = new HashMap<>();

        for(TestCase tc : testCases)
            map.put(tc.getId(), tc);

        for(TestCase tc : testCases) {

            if(tc.getDependsOn() == null) continue;

            Iterator<String> it = tc.getDependsOn().iterator();

            while(it.hasNext()) {

                String dep = it.next();

                TestCase other = map.get(dep);

                if(other == null || other.getDependsOn() == null)
                    continue;

                if(other.getDependsOn().contains(tc.getId())) {

                    int p1 = lifecyclePriority(tc);
                    int p2 = lifecyclePriority(other);

                    if(p1 <= p2) {
                        TraceLogger.cycleBreak(tc.getId() + " → " + dep, dep);
                        it.remove();
                    }
                    else {
                        TraceLogger.cycleBreak(dep + " → " + tc.getId(), tc.getId());
                        other.getDependsOn().remove(tc.getId());
                    }
                }
            }
        }
    }

    private static void removeInvalidPlaceholders(
            List<TestCase> tests) {

        for (TestCase tc : tests) {

            if (tc.getBody() == null)
                continue;

            cleanObject(tc.getBody(), tc.getDependsOn());
        }
    }

    private static void cleanObject(
            Object obj,
            List<String> dependsOn) {

        if (obj instanceof Map) {

            Map<String,Object> map = (Map<String,Object>) obj;

            for (String key : new ArrayList<>(map.keySet())) {

                Object value = map.get(key);

                if (value instanceof String s &&
                    s.startsWith("{{") && s.endsWith("}}")) {

                    String ref = s.substring(2, s.indexOf('.'));

                    if (dependsOn == null || !dependsOn.contains(ref)) {

                        // replace invalid placeholder
                        map.put(key, "<value>");
                    }

                } else {
                    cleanObject(value, dependsOn);
                }
            }
        }

        if (obj instanceof List) {

            List<?> list = (List<?>) obj;

            for (Object item : list) {
                cleanObject(item, dependsOn);
            }
        }
    }
}