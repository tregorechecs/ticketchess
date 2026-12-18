package com.github.gcolin.auth;

import com.github.gcolin.platform.AppContext;
import com.github.gcolin.platform.Config;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import javax.crypto.SecretKey;

/**
 * Issues and verifies application JWTs with an explicit purpose ({@code typ}) so tokens cannot be
 * reused across endpoints (desk ticket → login, magic link → cookie, etc.).
 */
public final class AuthTokens {

    public static final String TYP_MAGIC_LOGIN = "magic_login";
    public static final String TYP_SESSION = "session";
    public static final String TYP_DESK = "desk";

    public static final long DEFAULT_LOGIN_TTL_MS = 1000L * 60 * 60 * 24 * 30;
    public static final long DEFAULT_SESSION_TTL_MS = DEFAULT_LOGIN_TTL_MS;
    public static final long DEFAULT_DESK_TTL_MS = 1000L * 60 * 60 * 12;

    /**
     * Tokens issued before this instant without a {@code typ} claim are accepted as {@code
     * magic_login} / {@code session} when they also lack a {@code scope} claim. Remove this grace
     * period once all outstanding 30-day tokens have expired.
     */
    static final Instant LEGACY_CUTOFF = Instant.parse("2026-12-19T00:00:00Z");

    private AuthTokens() {}

    public static String issue(String email, String issuer, String typ, long ttlMs) {
        return issue(email, issuer, typ, ttlMs, Map.of());
    }

    public static String issue(
            String email, String issuer, String typ, long ttlMs, Map<String, Object> extraClaims) {
        return issue(email, issuer, typ, ttlMs, extraClaims, signingKey());
    }

    public static String issue(
            String email,
            String issuer,
            String typ,
            long ttlMs,
            Map<String, Object> extraClaims,
            SecretKey key) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("email is required");
        }
        if (typ == null || typ.isBlank()) {
            throw new IllegalArgumentException("typ is required");
        }
        if (key == null) {
            throw new IllegalArgumentException("signing key is required");
        }
        String safeIssuer = issuer == null || issuer.isBlank() ? email.trim() : issuer.trim();
        var builder = Jwts.builder()
                .subject(email.trim())
                .issuer(safeIssuer)
                .claim("typ", typ)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + ttlMs));
        if (extraClaims != null) {
            for (Map.Entry<String, Object> entry : extraClaims.entrySet()) {
                builder.claim(entry.getKey(), entry.getValue());
            }
        }
        return builder.signWith(key, Config.JWT_ALGORITHM).compact();
    }

    /**
     * Verifies the signature and ensures the token purpose matches {@code expectedTyp}. Returns
     * {@code null} when the token is missing, invalid, expired, or used for the wrong purpose.
     */
    public static Claims parse(String token, String expectedTyp) {
        return parse(token, expectedTyp, signingKey());
    }

    public static Claims parse(String token, String expectedTyp, SecretKey key) {
        if (token == null || token.isBlank() || expectedTyp == null || expectedTyp.isBlank() || key == null) {
            return null;
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return matchesPurpose(claims, expectedTyp) ? claims : null;
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    static boolean matchesPurpose(Claims claims, String expectedTyp) {
        if (claims == null || expectedTyp == null) {
            return false;
        }
        String typ = claims.get("typ", String.class);
        String scope = claims.get("scope", String.class);
        boolean deskToken = TYP_DESK.equals(typ) || TYP_DESK.equals(scope);

        // Desk tickets must never authenticate as magic_login / session.
        if (deskToken) {
            return TYP_DESK.equals(expectedTyp);
        }

        if (typ != null && !typ.isBlank()) {
            return expectedTyp.equals(typ);
        }

        // Legacy tokens (no typ): accepted only for magic_login/session, with no scope, before cutoff.
        if (TYP_DESK.equals(expectedTyp)) {
            return false;
        }
        if (scope != null && !scope.isBlank()) {
            return false;
        }
        Date issuedAt = claims.getIssuedAt();
        return issuedAt != null && issuedAt.toInstant().isBefore(LEGACY_CUTOFF);
    }

    private static SecretKey signingKey() {
        return AppContext.get().config().getKeys();
    }
}
