package com.github.gcolin.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.github.gcolin.platform.Config;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

class AuthTokensTest {

    private final SecretKey key = Keys.hmacShaKeyFor(
            "01234567890123456789012345678901234567890123456789012".getBytes(StandardCharsets.UTF_8));

    @Test
    void parseAcceptsMatchingTypAndRejectsCrossPurpose() {
        String magic = AuthTokens.issue("a@test.com", "A", AuthTokens.TYP_MAGIC_LOGIN, 60_000, Map.of(), key);
        String session = AuthTokens.issue("a@test.com", "A", AuthTokens.TYP_SESSION, 60_000, Map.of(), key);
        String desk = AuthTokens.issue(
                "a@test.com", "A", AuthTokens.TYP_DESK, 60_000, Map.of("scope", AuthTokens.TYP_DESK), key);

        assertEquals("a@test.com", AuthTokens.parse(magic, AuthTokens.TYP_MAGIC_LOGIN, key).getSubject());
        assertNull(AuthTokens.parse(magic, AuthTokens.TYP_SESSION, key));
        assertNull(AuthTokens.parse(session, AuthTokens.TYP_MAGIC_LOGIN, key));
        assertNull(AuthTokens.parse(desk, AuthTokens.TYP_MAGIC_LOGIN, key));
        assertNull(AuthTokens.parse(desk, AuthTokens.TYP_SESSION, key));
        assertNotNull(AuthTokens.parse(desk, AuthTokens.TYP_DESK, key));
    }

    @Test
    void legacyTokenWithoutTypAcceptedBeforeCutoff() {
        String legacy = Jwts.builder()
                .subject("legacy@test.com")
                .issuer("Legacy")
                .issuedAt(Date.from(AuthTokens.LEGACY_CUTOFF.minusSeconds(60)))
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key, Config.JWT_ALGORITHM)
                .compact();

        Claims magic = AuthTokens.parse(legacy, AuthTokens.TYP_MAGIC_LOGIN, key);
        Claims session = AuthTokens.parse(legacy, AuthTokens.TYP_SESSION, key);
        assertNotNull(magic);
        assertNotNull(session);
        assertNull(AuthTokens.parse(legacy, AuthTokens.TYP_DESK, key));
    }

    @Test
    void legacyDeskScopeAcceptedOnlyAsDesk() {
        String legacyDesk = Jwts.builder()
                .subject("desk@test.com")
                .claim("scope", "desk")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key, Config.JWT_ALGORITHM)
                .compact();

        assertNotNull(AuthTokens.parse(legacyDesk, AuthTokens.TYP_DESK, key));
        assertNull(AuthTokens.parse(legacyDesk, AuthTokens.TYP_MAGIC_LOGIN, key));
        assertNull(AuthTokens.parse(legacyDesk, AuthTokens.TYP_SESSION, key));
    }
}
