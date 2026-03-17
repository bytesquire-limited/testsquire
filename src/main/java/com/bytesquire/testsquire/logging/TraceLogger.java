package com.bytesquire.testsquire.logging;

import com.bytesquire.testsquire.testing.TestCase;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Structured trace logger for Testsquire.
 *
 * Each logical phase writes to its own file under ./logs/ so that
 * the console stays clean while every detail is preserved for debugging.
 *
 * Channels
 * ────────
 *  DEPENDENCY     → logs/dependency_graph.log   (producer discovery, var replacement, dep detection)
 *  PLANNING       → logs/execution_plan.log     (topological sort, cycle breaks, final run order)
 *  SCHEMA         → logs/schema_fields.log      (resolved schemas, generated request/response fields)
 *  GENERATION     → logs/test_generation.log    (tag filter, skipped endpoints, generated test list)
 *  EXECUTION      → logs/test_execution.log     (runtime variable resolution, HTTP calls, extraction)
 */
public final class TraceLogger {

    // ─── channels ─────────────────────────────────────────────────────────────

    public enum Channel {
        DEPENDENCY ("dependency_graph.log"),
        PLANNING   ("execution_plan.log"),
        SCHEMA     ("schema_fields.log"),
        GENERATION ("test_generation.log"),
        EXECUTION  ("test_execution.log"),
        RESULTS    ("test_results.log");

        final String filename;
        Channel(String filename) { this.filename = filename; }
    }

    // ─── internals ────────────────────────────────────────────────────────────

    private static final Map<Channel, PrintWriter> WRITERS = new EnumMap<>(Channel.class);
    private static final int WIDTH = 100;
    private static final DateTimeFormatter TS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** Accumulated test results — one entry per executed test case. */
    private static final List<String[]> TEST_RESULTS = Collections.synchronizedList(new ArrayList<>());
    private static final AtomicBoolean SUMMARY_PRINTED = new AtomicBoolean(false);

    private TraceLogger() {}

    // ─── shutdown hook — ensures logs are flushed even under mvn test ─────────

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (!TEST_RESULTS.isEmpty() && !SUMMARY_PRINTED.get()) {
                _writeSummary();
            }
            for (PrintWriter pw : WRITERS.values()) {
                pw.flush();
                pw.close();
            }
        }, "testsquire-log-shutdown"));
    }

    // ─── writer (lazy-init, file overwritten fresh each JVM run) ──────────────

    private static synchronized PrintWriter writer(Channel ch) {
        return WRITERS.computeIfAbsent(ch, c -> {
            try {
                Files.createDirectories(Path.of("logs"));
                Path file = Path.of("logs", c.filename);
                PrintWriter pw = new PrintWriter(new FileWriter(file.toFile(), false), true);
                // file header
                String banner = "  Testsquire — " + c.name() + " trace   ["
                        + LocalDateTime.now().format(TS) + "]";
                pw.println(box(banner));
                pw.println();
                return pw;
            } catch (IOException e) {
                throw new RuntimeException("Cannot open log: " + c.filename, e);
            }
        });
    }

    // ─── core API ─────────────────────────────────────────────────────────────

    public static void log(Channel ch, String msg)  { writer(ch).println(msg); }
    public static void blank(Channel ch)            { writer(ch).println();    }

    public static void section(Channel ch, String title) {
        PrintWriter pw = writer(ch);
        pw.println();
        pw.println("  " + repeat('─', WIDTH - 2));
        pw.println("  " + title.toUpperCase());
        pw.println("  " + repeat('─', WIDTH - 2));
        pw.println();
    }

    // ─── convenience shortcuts ────────────────────────────────────────────────

    public static void dep(String msg)  { log(Channel.DEPENDENCY, msg); }
    public static void plan(String msg) { log(Channel.PLANNING,   msg); }
    public static void schema(String msg){ log(Channel.SCHEMA,    msg); }
    public static void gen(String msg)  { log(Channel.GENERATION, msg); }
    public static void exec(String msg) { log(Channel.EXECUTION,  msg); }

    // ─── dependency graph ─────────────────────────────────────────────────────

    /**
     * Renders a formatted dependency table to dependency_graph.log.
     */
    public static void depGraph(List<TestCase> testCases, String label) {
        if (testCases == null || testCases.isEmpty()) return;
        section(Channel.DEPENDENCY, label);
        _renderDepTable(writer(Channel.DEPENDENCY), testCases);
        _depStats(writer(Channel.DEPENDENCY), testCases);
    }

    /**
     * Renders a formatted execution-order table to execution_plan.log.
     */
    public static void executionPlan(List<TestCase> sorted) {
        if (sorted == null || sorted.isEmpty()) return;
        section(Channel.PLANNING, "Planned Execution Order");

        PrintWriter pw = writer(Channel.PLANNING);
        String[] headers = { "#", "ID", "METHOD", "ENDPOINT", "DEPENDS ON" };
        List<String[]> rows = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            TestCase tc = sorted.get(i);
            rows.add(new String[]{
                String.valueOf(i + 1),
                tc.getId(),
                tc.getMethod(),
                tc.getEndpoint(),
                joinDeps(tc)
            });
        }
        renderTable(pw, headers, rows);
        pw.println();
        pw.printf("  Total: %d test cases queued%n", sorted.size());
        pw.println();
    }

    /**
     * Logs a path-variable → placeholder replacement.
     * e.g.  TC_003  /users/{id}   {id}  →  {{TC_001.userId}}  (via TC_001)
     */
    public static void pathVarLink(String tcId, String endpoint,
                                   String var, String producerId, String replacement) {
        writer(Channel.DEPENDENCY).printf(
            "    %-8s  %-45s  {%s}  →  %-30s  (producer: %s)%n",
            tcId, truncate(endpoint, 45), var, replacement, producerId
        );
    }

    /**
     * Logs a producer selection event.
     * e.g.  userId  ←  TC_001  POST /users/register  (for TC_004)
     */
    public static void producerPicked(String field, String producerId,
                                      String currentId, String producerEndpoint) {
        writer(Channel.DEPENDENCY).printf(
            "    %-22s  ←  %-8s  %-40s  (for %s)%n",
            field, producerId, truncate(producerEndpoint, 40), currentId
        );
    }

    /**
     * Logs a cycle-break decision.
     */
    public static void cycleBreak(String removed, String kept) {
        writer(Channel.PLANNING).printf(
            "  ⚡ Cycle break: removed edge  %s  →  %s%n", removed, kept
        );
    }

    // ─── schema fields ────────────────────────────────────────────────────────

    /**
     * Renders a schema table showing field → type → generated value for a test case.
     * Called by TestCaseBuilder after the request body is generated.
     */
    public static void schemaFields(String tcId, String method, String endpoint,
                                    Map<String, Object> props, Map<String, Object> body) {
        Channel ch = Channel.SCHEMA;
        PrintWriter pw = writer(ch);
        pw.println();
        pw.println("  " + repeat('─', WIDTH - 2));
        pw.printf("  %s  %-7s  %s%n", tcId, method, endpoint);
        pw.println("  " + repeat('─', WIDTH - 2));

        if (props == null || props.isEmpty()) {
            pw.println("  (no request body schema)");
            pw.println();
            return;
        }

        String[] headers = { "FIELD", "TYPE", "VALUE / PLACEHOLDER" };
        List<String[]> rows = new ArrayList<>();
        for (String field : props.keySet()) {
            Object raw = props.get(field);
            String type = "?";
            if (raw instanceof Map<?, ?> fd) {
                Object t = fd.get("type");
                if (t != null) type = t.toString();
            }
            Object val = body != null ? body.get(field) : null;
            rows.add(new String[]{ field, type, val == null ? "" : String.valueOf(val) });
        }
        renderTable(pw, headers, rows);
        pw.println();
    }

    /**
     * Logs expected-response fields and extract mappings for a test case.
     */
    public static void responseFields(String tcId, Map<String, Object> expectedResponse,
                                      Map<String, String> extract) {
        if ((expectedResponse == null || expectedResponse.isEmpty())
                && (extract == null || extract.isEmpty())) return;

        Channel ch = Channel.SCHEMA;
        PrintWriter pw = writer(ch);
        pw.printf("  %s  — expected response & extract%n", tcId);

        if (extract != null && !extract.isEmpty()) {
            String[] headers = { "EXTRACT KEY", "JSON PATH" };
            List<String[]> rows = new ArrayList<>();
            extract.forEach((k, v) -> rows.add(new String[]{ k, v }));
            renderTable(pw, headers, rows);
        }
        pw.println();
    }

    // ─── execution events ─────────────────────────────────────────────────────

    /**
     * Logs a runtime variable resolution event.
     */
    public static void varResolved(String key, Object value) {
        writer(Channel.EXECUTION).printf(
            "  resolve  {{%-35s}}  →  %s%n", key, value
        );
    }

    /**
     * Logs a schema-example path variable resolution.
     */
    public static void pathVarResolved(String var, Object example, boolean usedDefault) {
        writer(Channel.EXECUTION).printf(
            "  path     {%-36s}  →  %s%s%n",
            var, example, usedDefault ? "  (default)" : ""
        );
    }

    /**
     * Logs a single test case start.
     */
    public static void testStart(String tcId, String name, String method, String endpoint) {
        Channel ch = Channel.EXECUTION;
        PrintWriter pw = writer(ch);
        pw.println();
        pw.println("  " + repeat('─', WIDTH - 2));
        pw.printf("  %s  %s  %s%n", tcId, name, "");
        pw.printf("  %s  %s%n", method, endpoint);
        pw.println("  " + repeat('─', WIDTH - 2));
    }

    /**
     * Logs a resolved endpoint.
     */
    public static void resolvedEndpoint(String raw, String resolved) {
        writer(Channel.EXECUTION).printf(
            "  endpoint  raw:      %s%n            resolved: %s%n", raw, resolved
        );
    }

    /**
     * Logs an extraction result.
     */
    public static void extracted(String tcId, String key, Object value) {
        writer(Channel.EXECUTION).printf(
            "  extract  %-35s  =  %s%n", tcId + "." + key, value
        );
    }

    /**
     * Logs an extraction warning.
     */
    public static void extractionWarning(String key, String reason) {
        writer(Channel.EXECUTION).printf(
            "  WARNING  %-35s  —  %s%n", key, reason
        );
    }

    /**
     * Logs HTTP response status.
     */
    public static void httpStatus(int status, int expected) {
        String mark = status == expected ? "✓" : "✗";
        writer(Channel.EXECUTION).printf(
            "  %s  HTTP %d  (expected %d)%n", mark, status, expected
        );
    }

    /**
     * Logs test result (pass/fail).
     */
    public static void testResult(String tcId, boolean passed, String detail) {
        Channel ch = Channel.EXECUTION;
        PrintWriter pw = writer(ch);
        if (passed) {
            pw.printf("  PASS  %s%n", tcId);
        } else {
            pw.printf("  FAIL  %s  — %s%n", tcId, detail);
        }
    }

    // ─── test results ─────────────────────────────────────────────────────────

    /**
     * Records a single test result. Call this once per test case (pass or fail).
     * Results are accumulated and written to test_results.log via printTestSummary().
     */
    public static void recordResult(String tcId, String name,
                                    String method, String endpoint,
                                    boolean passed, String failureMsg) {
        int seq = TEST_RESULTS.size() + 1;
        TEST_RESULTS.add(new String[]{
            String.valueOf(seq),
            tcId,
            method,
            name,
            passed ? "PASS" : "FAIL",
            failureMsg == null ? "" : failureMsg
        });
    }

    /**
     * Renders the full test results summary to test_results.log.
     * Safe to call multiple times — only writes once.
     */
    public static void printTestSummary() {
        if (!SUMMARY_PRINTED.compareAndSet(false, true)) return;
        _writeSummary();
    }

    private static void _writeSummary() {
        if (TEST_RESULTS.isEmpty()) return;

        PrintWriter pw = writer(Channel.RESULTS);

        long passed  = TEST_RESULTS.stream().filter(r -> "PASS".equals(r[4])).count();
        long failed  = TEST_RESULTS.stream().filter(r -> "FAIL".equals(r[4])).count();
        int  total   = TEST_RESULTS.size();

        // ── results table ──────────────────────────────────────────────────
        pw.println();
        pw.println("  " + repeat('─', WIDTH - 2));
        pw.printf ("  TEST RESULTS   Total: %-4d  Passed: %-4d  Failed: %d%n", total, passed, failed);
        pw.println("  " + repeat('─', WIDTH - 2));
        pw.println();

        String[] headers = { "#", "TC", "METHOD", "TEST NAME", "RESULT" };
        List<String[]> rows = new ArrayList<>();
        for (String[] r : TEST_RESULTS) {
            rows.add(new String[]{ r[0], r[1], r[2], r[3], r[4] });
        }
        renderTable(pw, headers, rows);

        // ── failure detail ─────────────────────────────────────────────────
        List<String[]> failures = TEST_RESULTS.stream()
                .filter(r -> "FAIL".equals(r[4]))
                .toList();

        if (!failures.isEmpty()) {
            pw.println();
            pw.println("  " + repeat('─', WIDTH - 2));
            pw.println("  FAILURE DETAIL");
            pw.println("  " + repeat('─', WIDTH - 2));
            pw.println();
            for (String[] r : failures) {
                pw.printf("  ✗  %s  %s  %s%n", r[1], r[2], r[3]);
                if (!r[5].isEmpty()) {
                    pw.printf("     %s%n", r[5]);
                }
                pw.println();
            }
        }

        pw.println("  " + repeat('─', WIDTH - 2));
        pw.printf ("  Run completed at: %s%n", LocalDateTime.now().format(TS));
        pw.println("  " + repeat('─', WIDTH - 2));
        pw.flush();
    }

    /**
     * Writes the full exception stack trace to the given channel's log file.
     * Keeps the console clean — only a brief one-liner should appear there.
     */
    public static void stackTrace(Channel ch, Throwable e) {
        PrintWriter pw = writer(ch);
        pw.println();
        pw.println("  " + repeat('─', WIDTH - 2));
        pw.println("  EXCEPTION: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        pw.println("  " + repeat('─', WIDTH - 2));
        for (StackTraceElement el : e.getStackTrace()) {
            pw.println("    at " + el);
        }
        if (e.getCause() != null) {
            pw.println("  Caused by: " + e.getCause());
            for (StackTraceElement el : e.getCause().getStackTrace()) {
                pw.println("    at " + el);
            }
        }
        pw.println();
    }

    /**
     * Logs a failure summary list to the execution log.
     * Callers should also print a brief summary to stderr for console visibility.
     */
    public static void failureSummary(List<String> failedTests) {
        if (failedTests == null || failedTests.isEmpty()) return;
        Channel ch = Channel.EXECUTION;
        PrintWriter pw = writer(ch);
        pw.println();
        pw.println("  " + repeat('═', WIDTH - 2));
        pw.printf("  FAILED TESTS (%d)%n", failedTests.size());
        pw.println("  " + repeat('═', WIDTH - 2));
        failedTests.forEach(t -> pw.println("  ✗  " + t));
        pw.println();
    }

    // ─── close ────────────────────────────────────────────────────────────────

    public static synchronized void close() {
        System.out.println("📁 Trace logs written to: " + Path.of("logs").toAbsolutePath());
        for (Map.Entry<Channel, PrintWriter> e : WRITERS.entrySet()) {
            e.getValue().flush();
            e.getValue().close();
        }
        WRITERS.clear();
    }

    // ─── table renderer ───────────────────────────────────────────────────────

    /** Renders a table directly to the given channel's log file. */
    public static void renderTable(Channel ch, String[] headers, List<String[]> rows) {
        renderTable(writer(ch), headers, rows);
    }

    public static void renderTable(PrintWriter pw, String[] headers, List<String[]> rows) {
        int cols = headers.length;
        int[] w = new int[cols];

        for (int i = 0; i < cols; i++) w[i] = headers[i].length();
        for (String[] row : rows)
            for (int i = 0; i < Math.min(cols, row.length); i++)
                if (row[i] != null) w[i] = Math.max(w[i], row[i].length());

        // cap last column so table stays within WIDTH
        w[cols - 1] = Math.min(w[cols - 1], 60);

        String top = border(w, "  ┌", "─", "┬", "┐");
        String mid = border(w, "  ├", "─", "┼", "┤");
        String bot = border(w, "  └", "─", "┴", "┘");

        pw.println(top);
        pw.println(row(w, headers));
        pw.println(mid);
        for (String[] r : rows) pw.println(row(w, r));
        pw.println(bot);
    }

    // ─── private helpers ──────────────────────────────────────────────────────

    private static void _renderDepTable(PrintWriter pw, List<TestCase> testCases) {
        String[] headers = { "ID", "METHOD", "ENDPOINT", "DEPENDS ON" };
        List<String[]> rows = new ArrayList<>();
        for (TestCase tc : testCases) {
            rows.add(new String[]{ tc.getId(), tc.getMethod(), tc.getEndpoint(), joinDeps(tc) });
        }
        renderTable(pw, headers, rows);
    }

    private static void _depStats(PrintWriter pw, List<TestCase> testCases) {
        long roots = testCases.stream()
                .filter(tc -> tc.getDependsOn() == null || tc.getDependsOn().isEmpty())
                .count();
        long withDeps = testCases.size() - roots;
        pw.println();
        pw.printf("  %d test cases  │  %d with dependencies  │  %d root(s)%n",
                testCases.size(), withDeps, roots);
        pw.println();
    }

    private static String joinDeps(TestCase tc) {
        return (tc.getDependsOn() == null || tc.getDependsOn().isEmpty())
                ? "—" : String.join(", ", tc.getDependsOn());
    }

    private static String border(int[] w, String left, String fill, String mid, String right) {
        StringBuilder sb = new StringBuilder(left);
        for (int i = 0; i < w.length; i++) {
            sb.append(fill.repeat(w[i] + 2));
            sb.append(i < w.length - 1 ? mid : right);
        }
        return sb.toString();
    }

    private static String row(int[] w, String[] cells) {
        StringBuilder sb = new StringBuilder("  │");
        for (int i = 0; i < w.length; i++) {
            String cell = (i < cells.length && cells[i] != null) ? cells[i] : "";
            if (cell.length() > w[i]) cell = cell.substring(0, w[i] - 1) + "…";
            sb.append(String.format(" %-" + w[i] + "s │", cell));
        }
        return sb.toString();
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    private static String repeat(char c, int n) {
        return String.valueOf(c).repeat(Math.max(0, n));
    }

    private static String box(String text) {
        String line = repeat('═', text.length() + 2);
        return "╔" + line + "╗\n║ " + text + " ║\n╚" + line + "╝";
    }
}