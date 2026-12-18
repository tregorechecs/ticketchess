package com.github.gcolin.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Verifies OIDC {@code id_token} signatures locally using a cached JWKS document and validates
 * standard claims ({@code iss}, {@code aud}, {@code exp}, {@code nonce}, {@code email_verified}).
 */
public class OidcIdTokenVerifier {

    private static final long CACHE_TTL_MS = Duration.ofHours(1).toMillis();
    private static final long REFRESH_COOLDOWN_MS = Duration.ofSeconds(30).toMillis();
    private static final Set<String> ALLOWED_ALGS = Set.of("RS256", "RS384", "RS512");

    private final JwksFetcher fetcher;
    private final Map<String, CachedJwks> cacheByUrl = new ConcurrentHashMap<>();

    @FunctionalInterface
    public interface JwksFetcher {
        String fetch(String jwksUrl) throws IOException, InterruptedException;
    }

    private record CachedJwks(Map<String, PublicKey> keysByKid, PublicKey singleFallback, long fetchedAtMs) {
        boolean isExpired(long now) {
            return now - fetchedAtMs > CACHE_TTL_MS;
        }

        boolean canRefresh(long now) {
            return now - fetchedAtMs > REFRESH_COOLDOWN_MS;
        }
    }

    public OidcIdTokenVerifier() {
        this(OidcIdTokenVerifier::httpFetch);
    }

    public OidcIdTokenVerifier(JwksFetcher fetcher) {
        this.fetcher = fetcher;
    }

    public Claims verify(
            String idToken,
            String jwksUrl,
            String expectedIssuer,
            String expectedClientId,
            String expectedNonce)
            throws IOException, InterruptedException, JwtException {
        if (idToken == null || idToken.isBlank()) {
            throw new JwtException("Missing id_token");
        }
        if (jwksUrl == null || jwksUrl.isBlank()) {
            throw new JwtException("JWKS URL is not configured");
        }

        String[] parts = idToken.split("\\.");
        if (parts.length != 3) {
            throw new JwtException("Malformed id_token");
        }

        JSONObject header = new JSONObject(new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8));
        String alg = header.optString("alg", "");
        if (!ALLOWED_ALGS.contains(alg)) {
            throw new JwtException("Unsupported id_token alg: " + alg);
        }
        String kid = header.optString("kid", null);

        PublicKey key = resolveKey(jwksUrl, kid);
        if (key == null) {
            throw new JwtException("No matching JWK found for kid=" + kid);
        }

        Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(idToken).getPayload();

        validateIssuer(claims, expectedIssuer);
        validateAudience(claims, expectedClientId);
        validateNonce(claims, expectedNonce);
        validateEmailVerified(claims);

        return claims;
    }

    private PublicKey resolveKey(String jwksUrl, String kid) throws IOException, InterruptedException {
        long now = System.currentTimeMillis();
        CachedJwks entry = cacheByUrl.get(jwksUrl);
        if (entry == null || entry.isExpired(now)) {
            entry = refresh(jwksUrl, now);
        }
        PublicKey key = lookupKey(entry, kid);
        if (key == null && entry.canRefresh(now)) {
            entry = refresh(jwksUrl, now);
            key = lookupKey(entry, kid);
        }
        return key;
    }

    private PublicKey lookupKey(CachedJwks entry, String kid) {
        if (kid != null && !kid.isBlank()) {
            return entry.keysByKid().get(kid);
        }
        return entry.singleFallback();
    }

    private CachedJwks refresh(String jwksUrl, long now) throws IOException, InterruptedException {
        String json = fetcher.fetch(jwksUrl);
        CachedJwks parsed = parseJwks(json, now);
        cacheByUrl.put(jwksUrl, parsed);
        return parsed;
    }

    private static CachedJwks parseJwks(String json, long now) {
        JSONObject root = new JSONObject(json);
        JSONArray keys = root.optJSONArray("keys");
        if (keys == null || keys.isEmpty()) {
            return new CachedJwks(Collections.emptyMap(), null, now);
        }
        Map<String, PublicKey> byKid = new HashMap<>();
        PublicKey firstRsa = null;
        int rsaCount = 0;
        for (int i = 0; i < keys.length(); i++) {
            JSONObject jwk = keys.getJSONObject(i);
            if (!"RSA".equalsIgnoreCase(jwk.optString("kty", ""))) {
                continue;
            }
            String use = jwk.optString("use", "sig");
            if (!use.isBlank() && !"sig".equalsIgnoreCase(use)) {
                continue;
            }
            String n = jwk.optString("n", null);
            String e = jwk.optString("e", null);
            if (n == null || e == null) {
                continue;
            }
            PublicKey pub = buildRsaPublicKey(n, e);
            rsaCount++;
            if (firstRsa == null) {
                firstRsa = pub;
            }
            String kid = jwk.optString("kid", null);
            if (kid != null && !kid.isBlank()) {
                byKid.put(kid, pub);
            }
        }
        PublicKey singleFallback = rsaCount == 1 ? firstRsa : null;
        return new CachedJwks(Collections.unmodifiableMap(byKid), singleFallback, now);
    }

    private static PublicKey buildRsaPublicKey(String nB64, String eB64) {
        try {
            BigInteger modulus = new BigInteger(1, Base64.getUrlDecoder().decode(nB64));
            BigInteger exponent = new BigInteger(1, Base64.getUrlDecoder().decode(eB64));
            return KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(modulus, exponent));
        } catch (Exception ex) {
            throw new JwtException("Invalid RSA JWK", ex);
        }
    }

    private static void validateIssuer(Claims claims, String expectedIssuer) {
        if (expectedIssuer == null || expectedIssuer.isBlank()) {
            return;
        }
        String iss = claims.getIssuer();
        if (iss == null || !trimTrailingSlash(iss).equals(trimTrailingSlash(expectedIssuer))) {
            throw new JwtException("Invalid id_token issuer: " + iss);
        }
    }

    private static void validateAudience(Claims claims, String expectedClientId) {
        if (expectedClientId == null || expectedClientId.isBlank()) {
            return;
        }
        Set<String> aud = claims.getAudience();
        if (aud == null || !aud.contains(expectedClientId)) {
            throw new JwtException("Invalid id_token audience: " + aud);
        }
    }

    private static void validateNonce(Claims claims, String expectedNonce) {
        if (expectedNonce == null || expectedNonce.isBlank()) {
            return;
        }
        String actual = claims.get("nonce", String.class);
        if (actual == null
                || !MessageDigest.isEqual(
                        actual.getBytes(StandardCharsets.UTF_8),
                        expectedNonce.getBytes(StandardCharsets.UTF_8))) {
            throw new JwtException("Invalid id_token nonce");
        }
    }

    private static void validateEmailVerified(Claims claims) {
        Object verified = claims.get("email_verified");
        if (verified instanceof Boolean b && !b) {
            throw new JwtException("Email is not verified by identity provider");
        }
        if (verified instanceof String s && "false".equalsIgnoreCase(s)) {
            throw new JwtException("Email is not verified by identity provider");
        }
    }

    private static String trimTrailingSlash(String value) {
        String trimmed = value.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String httpFetch(String jwksUrl) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(jwksUrl))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            throw new IOException("JWKS fetch failed with HTTP " + response.statusCode());
        }
        return response.body();
    }
}
