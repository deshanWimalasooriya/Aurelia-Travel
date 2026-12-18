package com.aureliatravel.backend.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Generates and validates HMAC-SHA256 JWTs.
 *
 * <p>Two token types share the signing key and are never interchangeable:
 * <ul>
 *   <li>{@code access}: the session token (cookie / Bearer), carries the user's token_version.</li>
 *   <li>{@code 2fa}: a 5-minute ticket proving the password step passed; only
 *       {@code /api/auth/verify-2fa-login} accepts it.</li>
 * </ul>
 *
 * <p>The secret has no default: the application refuses to start when JWT_SECRET is
 * missing, shorter than 32 bytes, or a known placeholder (NS-08).
 */
@Service
public class JwtService {

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_TWO_FACTOR = "2fa";
    public static final long TWO_FACTOR_TTL_MS = 5 * 60 * 1000L;
    static final int MIN_SECRET_BYTES = 32;

    /** Values that have appeared in this public repository and must never sign production tokens. */
    private static final Set<String> KNOWN_PUBLIC_SECRETS = Set.of(
            "aurelia-travel-super-secret-jwt-key-change-in-production-256bit",
            "replace-with-secure-256-bit-random-secret-key"
    );

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtService(
            @Value("${aurelia.jwt.secret:}") String secret,
            @Value("${aurelia.jwt.expiration-ms:604800000}") long expirationMs
    ) {
        validateSecret(secret);
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    static void validateSecret(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET is not set. Generate one with: openssl rand -base64 48");
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT_SECRET must be at least " + MIN_SECRET_BYTES + " bytes");
        }
        String lowered = secret.trim().toLowerCase(Locale.ROOT);
        if (KNOWN_PUBLIC_SECRETS.contains(lowered) || lowered.contains("change-in-production")
                || lowered.startsWith("replace-with")) {
            throw new IllegalStateException("JWT_SECRET is a published placeholder; generate a random secret");
        }
    }

    public String generateToken(Long userId, String email, String role, String firstName, String lastName, int tokenVersion) {
        Date now = new Date();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claims(Map.of(
                        "typ", TYPE_ACCESS,
                        "ver", tokenVersion,
                        "email", email,
                        "role", AuthUserPrincipal.normalizeRole(role),
                        "firstName", firstName != null ? firstName : "",
                        "lastName", lastName != null ? lastName : ""
                ))
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expirationMs))
                .signWith(signingKey)
                .compact();
    }

    /** Short-lived ticket issued after a correct password when the account has 2FA enabled. */
    public String generateTwoFactorToken(Long userId, int tokenVersion) {
        Date now = new Date();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claims(Map.of("typ", TYPE_TWO_FACTOR, "ver", tokenVersion))
                .issuedAt(now)
                .expiration(new Date(now.getTime() + TWO_FACTOR_TTL_MS))
                .signWith(signingKey)
                .compact();
    }

    public Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /** Parses a token and checks it is of the expected type; throws {@link JwtException} otherwise. */
    public VerifiedToken verify(String token, String expectedType) {
        Claims claims = parseClaims(token);
        if (!expectedType.equals(claims.get("typ", String.class))) {
            throw new JwtException("Unexpected token type");
        }
        Integer ver = claims.get("ver", Integer.class);
        return new VerifiedToken(Long.parseLong(claims.getSubject()), ver != null ? ver : -1);
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    /** Subject and token_version of a signature-checked token. */
    public record VerifiedToken(Long userId, int tokenVersion) {}
}
