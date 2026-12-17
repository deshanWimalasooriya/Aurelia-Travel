package com.aureliatravel.backend.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

/**
 * Generates and validates HMAC-SHA256 JWT tokens for HTTP-only cookies and Bearer headers.
 */
@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtService(
            @Value("${aurelia.jwt.secret}") String secret,
            @Value("${aurelia.jwt.expiration-ms:604800000}") long expirationMs
    ) {
        String paddedSecret = secret.length() >= 32
                ? secret
                : (secret + "00000000000000000000000000000000").substring(0, 32);
        this.signingKey = Keys.hmacShaKeyFor(paddedSecret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public String generateToken(Long userId, String email, String role, String firstName, String lastName) {
        Date now = new Date();
        Date exp = new Date(now.getTime() + expirationMs);
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claims(Map.of(
                        "userId", userId,
                        "email", email,
                        "role", AuthUserPrincipal.normalizeRole(role),
                        "firstName", firstName != null ? firstName : "",
                        "lastName", lastName != null ? lastName : ""
                ))
                .issuedAt(now)
                .expiration(exp)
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

    public AuthUserPrincipal extractPrincipal(String token) {
        Claims claims = parseClaims(token);
        Long userId = Long.parseLong(claims.getSubject());
        String email = claims.get("email", String.class);
        String role = claims.get("role", String.class);
        String firstName = claims.get("firstName", String.class);
        String lastName = claims.get("lastName", String.class);
        return new AuthUserPrincipal(userId, email, role, firstName, lastName);
    }
}
