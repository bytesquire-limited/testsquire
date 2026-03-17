package com.bytesquire.testsquire.generator;

import com.bytesquire.testsquire.logging.TraceLogger;
import com.bytesquire.testsquire.testing.TestCase;

import java.util.*;

/**
 * Injects the correct Authorization header into every test case that needs one.
 *
 * When test.roles is configured, each endpoint's required roles (parsed from
 * the swagger security scopes) determine which setup login TC's token is used:
 *
 *   security:
 *     - bearerAuth: [ROLE_ADMIN]         → {{SETUP_ADMIN_LOGIN.token}}
 *     - bearerAuth: [ROLE_ADMIN, ROLE_USER] → {{SETUP_USER_LOGIN.token}} (least privileged match)
 *
 * When test.roles is NOT configured, falls back to the original behaviour:
 * uses the first test case that extracts "token".
 */
public class AuthInjector {

    private static final Set<String> AUTH_ENDPOINTS = Set.of("login", "register", "google-login");

    public static void inject(List<TestCase> testCases, Properties config) {

        String rolesStr = config.getProperty("test.roles", "").trim();

        if (rolesStr.isEmpty()) {
            injectSingleToken(testCases);
            return;
        }

        // Ordered list of configured roles (low → high privilege)
        List<String> configuredRoles = Arrays.stream(rolesStr.split(","))
                .map(String::trim)
                .filter(r -> !r.isEmpty())
                .toList();

        injectRoleAwareToken(testCases, configuredRoles);
    }

    // ── single-token fallback (original behaviour) ────────────────────────────

    private static void injectSingleToken(List<TestCase> testCases) {

        String tokenProducer = null;

        for (TestCase tc : testCases) {
            if (tc.getExtract() != null && tc.getExtract().containsKey("token")) {
                tokenProducer = tc.getId();
                break;
            }
        }

        if (tokenProducer == null) return;

        for (TestCase tc : testCases) {
            if (shouldSkip(tc, tokenProducer)) continue;
            tc.getHeaders().putIfAbsent("Authorization", "Bearer {{" + tokenProducer + ".token}}");
        }
    }

    // ── multi-role token injection ─────────────────────────────────────────────

    private static void injectRoleAwareToken(List<TestCase> testCases, List<String> configuredRoles) {

        // Default = first configured role (lowest privilege)
        String defaultRole = configuredRoles.get(0);
        String defaultToken = "Bearer {{" + RoleSetupGenerator.loginTcId(defaultRole) + ".token}}";

        for (TestCase tc : testCases) {

            // Skip setup TCs and auth endpoints — they don't need a token
            if (isSetupTc(tc)) continue;
            if (isAuthEndpoint(tc)) continue;
            if (tc.getHeaders().containsKey("Authorization")) continue;

            List<String> required = tc.getRequiredRoles();

            if (required == null || required.isEmpty()) {
                // No security annotation — use default role
                tc.getHeaders().put("Authorization", defaultToken);
                continue;
            }

            // Normalise: "ROLE_ADMIN" → "ADMIN"
            List<String> normalised = required.stream()
                    .map(r -> r.startsWith("ROLE_") ? r.substring(5) : r)
                    .toList();

            // Pick the least-privileged configured role that satisfies the requirement
            String chosenRole = configuredRoles.stream()
                    .filter(normalised::contains)
                    .findFirst()
                    .orElse(defaultRole);

            String tokenRef = "Bearer {{" + RoleSetupGenerator.loginTcId(chosenRole) + ".token}}";
            tc.getHeaders().put("Authorization", tokenRef);

            TraceLogger.plan(String.format("  auth  %-10s → %s  (required: %s)",
                    tc.getId(), chosenRole, required));
        }
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static boolean isSetupTc(TestCase tc) {
        return tc.getId() != null && tc.getId().startsWith("SETUP_");
    }

    private static boolean isAuthEndpoint(TestCase tc) {
        String ep = tc.getEndpoint();
        if (ep == null) return false;
        String lower = ep.toLowerCase();
        return AUTH_ENDPOINTS.stream().anyMatch(lower::contains);
    }

    private static boolean shouldSkip(TestCase tc, String tokenProducerId) {
        if (tc.getId().equals(tokenProducerId)) return true;
        if (isSetupTc(tc)) return true;
        return isAuthEndpoint(tc);
    }
}