package com.aureliatravel.backend.security;

import com.aureliatravel.backend.entity.User;
import com.aureliatravel.backend.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Extracts the access JWT from the Authorization Bearer header or the HTTP-only cookie and
 * populates the SecurityContext.
 *
 * <p>The token only identifies the user. Role, name and status are read from the database on
 * every request, so suspension, deletion, role changes and logout (token_version bump) take
 * effect immediately instead of when the 7-day token expires (NS-10).
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final String cookieName;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            UserRepository userRepository,
            @Value("${aurelia.jwt.cookie-name:token}") String cookieName
    ) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.cookieName = cookieName;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String token = resolveToken(request);
        if (token != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            authenticate(token).ifPresent(principal -> {
                UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        principal.getAuthorities()
                );
                auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(auth);
            });
        }
        filterChain.doFilter(request, response);
    }

    /**
     * Returns the principal for a valid, current access token. Invalid, expired, revoked tokens
     * and tokens of inactive or deleted users leave the request anonymous.
     */
    Optional<AuthUserPrincipal> authenticate(String token) {
        JwtService.VerifiedToken verified;
        try {
            verified = jwtService.verify(token, JwtService.TYPE_ACCESS);
        } catch (Exception invalid) {
            return Optional.empty();
        }
        return userRepository.findByIdAndDeletedAtIsNull(verified.userId())
                .filter(user -> Boolean.TRUE.equals(user.getIsActive()))
                .filter(user -> user.getTokenVersion() == verified.tokenVersion())
                .map(JwtAuthenticationFilter::toPrincipal);
    }

    private static AuthUserPrincipal toPrincipal(User user) {
        return new AuthUserPrincipal(
                user.getId(), user.getEmail(), user.getRole(), user.getFirstName(), user.getLastName()
        );
    }

    private String resolveToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (cookieName.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }
}
