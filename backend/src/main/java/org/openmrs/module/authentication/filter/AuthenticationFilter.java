package org.openmrs.module.authentication.filter;

import org.openmrs.api.context.Context;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;

/**
 * Intercepts REST requests that require further authentication steps (e.g. TOTP).
 * Instead of issuing an HTTP 302 redirect (which browsers follow silently),
 * it returns a 200 JSON body with a "redirectUrl" field.  openmrsFetch() in
 * esm-core detects that field and navigates the SPA to the correct challenge page.
 *
 * Session attribute {@code AUTH_CHALLENGE} is set to the scheme name that still
 * needs to be satisfied so the frontend knows which form to render.
 */
public class AuthenticationFilter implements Filter {

    static final String AUTH_CHALLENGE_ATTR = "AUTH_CHALLENGE";
    static final String TOTP_SCHEME         = "totp";

    @Override
    public void init(FilterConfig filterConfig) {}

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest  request  = (HttpServletRequest)  req;
        HttpServletResponse response = (HttpServletResponse) res;

        // Only intercept REST API calls; let static assets pass through.
        if (!isRestRequest(request)) {
            chain.doFilter(req, res);
            return;
        }

        HttpSession session = request.getSession(false);

        if (requiresTotpChallenge(session)) {
            sendFakeRedirect(response, buildChallengeUrl(request, TOTP_SCHEME));
            return;
        }

        chain.doFilter(req, res);
    }

    @Override
    public void destroy() {}

    // -------------------------------------------------------------------------

    private boolean isRestRequest(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path != null && path.contains("/ws/rest/");
    }

    /**
     * Returns true when the user has a valid primary credential but has not yet
     * completed the secondary TOTP factor.
     */
    private boolean requiresTotpChallenge(HttpSession session) {
        if (session == null) return false;
        Object challenge = session.getAttribute(AUTH_CHALLENGE_ATTR);
        return TOTP_SCHEME.equals(challenge);
    }

    /**
     * Writes a 200 response whose JSON body contains a {@code redirectUrl}.
     * openmrsFetch() treats any response with this field as a navigation signal.
     */
    private void sendFakeRedirect(HttpServletResponse response, String redirectUrl)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(
            "{\"redirectUrl\":\"" + escapeJson(redirectUrl) + "\"}"
        );
    }

    private static final String LOGIN_URL = "/openmrs/spa/login";

    private String buildChallengeUrl(HttpServletRequest request, String scheme) {
        return LOGIN_URL + "?authScheme=" + scheme
            + "&returnUrl=" + encodeReturnUrl(request);
    }

    private String encodeReturnUrl(HttpServletRequest request) {
        try {
            return java.net.URLEncoder.encode(
                request.getRequestURI(), java.nio.charset.StandardCharsets.UTF_8.name()
            );
        } catch (Exception e) {
            return "/";
        }
    }

    private String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
