package org.openmrs.module.authentication.web;

import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.authentication.filter.AuthenticationFilter;
import org.openmrs.module.authentication.scheme.TotpAuthenticationScheme;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpSession;
import java.util.Map;

/**
 * REST endpoint consumed by the O3 TOTP challenge form.
 *
 * POST /ws/rest/v1/auth/totp/validate  — body: { "token": "123456" }
 * GET  /ws/rest/v1/auth/totp/status    — returns { "configured": true|false }
 */
@RestController
@RequestMapping("/ws/rest/v1/auth/totp")
public class TotpValidationController {

    private final TotpAuthenticationScheme totpScheme = new TotpAuthenticationScheme();

    @PostMapping("/validate")
    public ResponseEntity<Map<String, Object>> validate(
            @RequestBody Map<String, String> body,
            HttpSession session) {

        String token = body.get("token");
        User   user  = Context.getAuthenticatedUser();

        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", "Not authenticated"));
        }

        if (!totpScheme.validate(user, token)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", "Invalid or expired token"));
        }

        totpScheme.markChallengeComplete(session);
        return ResponseEntity.ok(Map.of("status", "success"));
    }

    @PostMapping("/status")
    public ResponseEntity<Map<String, Object>> status() {
        User user = Context.getAuthenticatedUser();
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String secret = Context.getUserService()
            .getUserAttribute(user, "authentication.totp.secret");
        return ResponseEntity.ok(Map.of("configured", secret != null && !secret.isEmpty()));
    }
}
