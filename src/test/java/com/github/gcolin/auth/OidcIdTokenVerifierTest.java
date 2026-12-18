package com.github.gcolin.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class OidcIdTokenVerifierTest {

    private static KeyPair keyPair;
    private static KeyPair otherKeyPair;
    private static String jwksJson;

    @BeforeAll
    static void initKeys() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        keyPair = gen.generateKeyPair();
        otherKeyPair = gen.generateKeyPair();
        jwksJson = toJwksJson("k1", (RSAPublicKey) keyPair.getPublic());
    }

    static String toJwksJson(String kid, RSAPublicKey pub) {
        JSONObject jwk = new JSONObject()
                .put("kty", "RSA")
                .put("use", "sig")
                .put("alg", "RS256")
                .put("kid", kid)
                .put("n", base64UrlUnsigned(pub.getModulus()))
                .put("e", base64UrlUnsigned(pub.getPublicExponent()));
        return new JSONObject().put("keys", new JSONArray().put(jwk)).toString();
    }

    private static String base64UrlUnsigned(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            byte[] trimmed = new byte[bytes.length - 1];
            System.arraycopy(bytes, 1, trimmed, 0, trimmed.length);
            bytes = trimmed;
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String signToken(
            KeyPair kp, String kid, String iss, String aud, Date exp, Boolean emailVerified, String nonce) {
        var builder = Jwts.builder()
                .header()
                .keyId(kid)
                .and()
                .subject("user-1")
                .issuer(iss)
                .audience()
                .add(aud)
                .and()
                .expiration(exp)
                .claim("email", "alice@example.com")
                .claim("name", "Alice");
        if (emailVerified != null) {
            builder.claim("email_verified", emailVerified);
        }
        if (nonce != null) {
            builder.claim("nonce", nonce);
        }
        return builder.signWith(kp.getPrivate(), Jwts.SIG.RS256).compact();
    }

    @Test
    void verifiesValidTokenAndCachesJwks() throws Exception {
        AtomicInteger fetches = new AtomicInteger();
        OidcIdTokenVerifier verifier = new OidcIdTokenVerifier(url -> {
            fetches.incrementAndGet();
            return jwksJson;
        });

        Date exp = new Date(System.currentTimeMillis() + 60_000);
        String token = signToken(keyPair, "k1", "https://sso.example.org", "ticketchess", exp, true, "n-123");

        Claims claims = verifier.verify(
                token, "https://sso.example.org/.well-known/jwks.json", "https://sso.example.org/", "ticketchess", "n-123");
        assertEquals("alice@example.com", claims.get("email", String.class));

        verifier.verify(
                token, "https://sso.example.org/.well-known/jwks.json", "https://sso.example.org", "ticketchess", "n-123");
        assertEquals(1, fetches.get());
    }

    @Test
    void rejectsWrongSignatureIssuerAudienceExpiredUnverifiedEmailAndNonce() {
        OidcIdTokenVerifier verifier = new OidcIdTokenVerifier(url -> jwksJson);
        Date future = new Date(System.currentTimeMillis() + 60_000);
        Date past = new Date(System.currentTimeMillis() - 60_000);

        String badSig = signToken(otherKeyPair, "k1", "https://sso.example.org", "ticketchess", future, true, null);
        assertThrows(
                JwtException.class,
                () -> verifier.verify(badSig, "jwks", "https://sso.example.org", "ticketchess", null));

        String badIss = signToken(keyPair, "k1", "https://other.example.org", "ticketchess", future, true, null);
        assertThrows(
                JwtException.class,
                () -> verifier.verify(badIss, "jwks", "https://sso.example.org", "ticketchess", null));

        String badAud = signToken(keyPair, "k1", "https://sso.example.org", "other-app", future, true, null);
        assertThrows(
                JwtException.class,
                () -> verifier.verify(badAud, "jwks", "https://sso.example.org", "ticketchess", null));

        String expired = signToken(keyPair, "k1", "https://sso.example.org", "ticketchess", past, true, null);
        assertThrows(
                JwtException.class,
                () -> verifier.verify(expired, "jwks", "https://sso.example.org", "ticketchess", null));

        String unverified = signToken(keyPair, "k1", "https://sso.example.org", "ticketchess", future, false, null);
        assertThrows(
                JwtException.class,
                () -> verifier.verify(unverified, "jwks", "https://sso.example.org", "ticketchess", null));

        String wrongNonce = signToken(keyPair, "k1", "https://sso.example.org", "ticketchess", future, true, "other");
        assertThrows(
                JwtException.class,
                () -> verifier.verify(wrongNonce, "jwks", "https://sso.example.org", "ticketchess", "expected"));

        String algNone = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes())
                + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString("{\"email\":\"a@b.c\"}".getBytes())
                + ".";
        assertThrows(
                JwtException.class,
                () -> verifier.verify(algNone, "jwks", "https://sso.example.org", "ticketchess", null));
    }
}
