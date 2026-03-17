package com.bytesquire.testsquire.generator;

import com.bytesquire.testsquire.logging.TraceLogger;
import com.bytesquire.testsquire.testing.TestCase;

import java.util.*;

/**
 * Generates a set of "SETUP" test cases — one register + one login per configured role.
 *
 * These run before all business API tests and produce role-specific tokens that
 * AuthInjector wires into the Authorization header of each endpoint.
 *
 * Config keys in testsquire.properties:
 *
 *   test.roles                      = USER,ADMIN          (comma-separated, ordered low→high privilege)
 *   role.register.endpoint          = /users/register     (default)
 *   role.login.endpoint             = /users/login        (default)
 *
 *   role.<ROLE>.password            = SecurePass123!
 *   role.<ROLE>.self.register       = true                (false = pre-seeded, skip register)
 *   role.<ROLE>.email               = admin@test.com      (only if self.register=false)
 */
public class RoleSetupGenerator {

    /** TC ID format for setup test cases */
    public static String registerTcId(String role) { return "SETUP_" + role + "_REGISTER"; }
    public static String loginTcId(String role)    { return "SETUP_" + role + "_LOGIN"; }

    public static List<TestCase> generate(Properties config) {

        String rolesStr = config.getProperty("test.roles", "").trim();

        if (rolesStr.isEmpty()) {
            TraceLogger.plan("  role setup skipped — test.roles not configured");
            return List.of();
        }

        List<String> roles = Arrays.stream(rolesStr.split(","))
                .map(String::trim)
                .filter(r -> !r.isEmpty())
                .toList();

        String registerEndpoint = config.getProperty("role.register.endpoint", "/users/register");
        String loginEndpoint    = config.getProperty("role.login.endpoint",    "/users/login");

        List<TestCase> setupTcs = new ArrayList<>();

        TraceLogger.section(TraceLogger.Channel.GENERATION, "Role Setup Test Cases");

        for (String role : roles) {

            boolean selfRegister = Boolean.parseBoolean(
                    config.getProperty("role." + role + ".self.register", "true"));
            String password = config.getProperty("role." + role + ".password", "SecurePass123!");

            String regId   = registerTcId(role);
            String loginId = loginTcId(role);

            if (selfRegister) {
                // ── REGISTER TC ──────────────────────────────────────────────────
                // Use "setup_<role>_" prefix so these credentials never collide with
                // the business-level register test case (TC_007 etc.) which uses "user_{{runId}}".
                String usernameVal = "setup_" + role.toLowerCase() + "_{{runId}}";
                String emailVal    = "setup_" + role.toLowerCase() + "_{{runId}}@test.com";

                TestCase registerTc = new TestCase();
                registerTc.setId(regId);
                registerTc.setName("Setup: Register " + role + " user");
                registerTc.setMethod("POST");
                registerTc.setEndpoint(registerEndpoint);
                registerTc.setEnabled(true);
                registerTc.setDependsOn(new ArrayList<>());
                registerTc.setHeaders(new HashMap<>());
                registerTc.setQueryParams(new HashMap<>());
                registerTc.setExpectedStatus(200);

                Map<String, Object> regBody = new LinkedHashMap<>();
                regBody.put("username", usernameVal);
                regBody.put("email",    emailVal);
                regBody.put("password", password);
                regBody.put("role",     role);
                registerTc.setBody(regBody);

                // Extract username and email so the login TC can reference them
                String usernameKey = role.toLowerCase() + "_username";
                String emailKey    = role.toLowerCase() + "_email";
                Map<String, String> regExtract = new LinkedHashMap<>();
                regExtract.put(usernameKey, "$.username");
                regExtract.put(emailKey,    "$.email");
                registerTc.setExtract(regExtract);

                setupTcs.add(registerTc);
                TraceLogger.gen("  " + regId + "  POST  " + registerEndpoint + "  (role=" + role + ")");

                // ── LOGIN TC (depends on register) ───────────────────────────────
                TestCase loginTc = buildLoginTc(loginId, role, password, loginEndpoint);
                loginTc.setDependsOn(new ArrayList<>(List.of(regId)));

                Map<String, Object> loginBody = new LinkedHashMap<>();
                loginBody.put("username", "{{" + regId + "." + usernameKey + "}}");
                loginBody.put("email",    "{{" + regId + "." + emailKey + "}}");
                loginBody.put("password", password);
                loginTc.setBody(loginBody);

                setupTcs.add(loginTc);

            } else {
                // ── LOGIN ONLY (pre-seeded credentials) ──────────────────────────
                String email    = config.getProperty("role." + role + ".email",    role.toLowerCase() + "@test.com");
                String username = config.getProperty("role." + role + ".username", "");

                TestCase loginTc = buildLoginTc(loginId, role, password, loginEndpoint);
                loginTc.setDependsOn(new ArrayList<>());

                Map<String, Object> loginBody = new LinkedHashMap<>();
                if (!username.isEmpty()) loginBody.put("username", username);
                loginBody.put("email",    email);
                loginBody.put("password", password);
                loginTc.setBody(loginBody);

                setupTcs.add(loginTc);
            }

            TraceLogger.gen("  " + loginId + "  POST  " + loginEndpoint + "  (role=" + role + ", extracts token)");
        }

        return setupTcs;
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static TestCase buildLoginTc(String id, String role, String password, String endpoint) {

        TestCase tc = new TestCase();
        tc.setId(id);
        tc.setName("Setup: Login as " + role);
        tc.setMethod("POST");
        tc.setEndpoint(endpoint);
        tc.setEnabled(true);
        tc.setHeaders(new HashMap<>());
        tc.setQueryParams(new HashMap<>());
        tc.setExpectedStatus(200);

        // Extract the token — field name is always "token"; TC ID disambiguates in placeholders
        Map<String, String> extract = new LinkedHashMap<>();
        extract.put("token", "$.token");
        tc.setExtract(extract);

        return tc;
    }
}