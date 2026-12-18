package com.aureliatravel.backend.config;

import com.aureliatravel.backend.security.CsrfHeaderFilter;
import com.aureliatravel.backend.security.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Configures stateless JWT authentication, credentialed CORS (including Firebase HTTPS origins), and RBAC policies.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RateLimitFilter rateLimitFilter;
    private final CsrfHeaderFilter csrfHeaderFilter;
    private final String frontendOrigin;
    private final String corsAllowedOrigins;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            RateLimitFilter rateLimitFilter,
            CsrfHeaderFilter csrfHeaderFilter,
            @Value("${aurelia.frontend-origin:http://localhost:5173}") String frontendOrigin,
            @Value("${aurelia.cors.allowed-origins:http://localhost:5173,http://localhost:5174,https://aurelia-travel-c595a.web.app,https://aurelia-travel-c595a.firebaseapp.com}") String corsAllowedOrigins
    ) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.rateLimitFilter = rateLimitFilter;
        this.csrfHeaderFilter = csrfHeaderFilter;
        this.frontendOrigin = frontendOrigin;
        this.corsAllowedOrigins = corsAllowedOrigins;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex.authenticationEntryPoint((req, res, authEx) -> {
                    res.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    res.setContentType("application/json");
                    res.getWriter().write("{\"success\":false,\"message\":\"Unauthorized: login required\"}");
                }))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                        .requestMatchers("/api/auth/**").permitAll()
                        .requestMatchers("/api/trips/shared/**", "/api/trips/feedback").permitAll()
                        .requestMatchers("/api/smart-plan/**").permitAll()
                        .requestMatchers("/api/bookings/guest", "/api/bookings/guest/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/hotels/**", "/api/rooms/**", "/api/amenities/**",
                                "/api/platform/settings/public", "/api/platform/stats/public", "/api/platform/public",
                                "/api/reviews/hotel/**", "/api/reviews/public").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/support/contact", "/api/platform/contact").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/chat/unread-count").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
                // NS-18: cookie-authenticated writes must carry X-Requested-With (CSRF guard).
                .addFilterBefore(csrfHeaderFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        Set<String> origins = new LinkedHashSet<>(List.of(
                "http://localhost:5173",
                "http://localhost:5174",
                "https://aurelia-travel-c595a.web.app",
                "https://aurelia-travel-c595a.firebaseapp.com"
        ));
        addOriginsFromCsv(origins, corsAllowedOrigins);
        addOriginsFromCsv(origins, frontendOrigin);

        config.setAllowedOrigins(List.copyOf(origins));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setExposedHeaders(List.of("Authorization", "Content-Disposition"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    private void addOriginsFromCsv(Set<String> target, String csv) {
        if (csv == null || csv.isBlank()) return;
        for (String part : csv.split(",")) {
            String trimmed = part.trim().replaceAll("/+$", "");
            if (!trimmed.isBlank()) {
                target.add(trimmed);
            }
        }
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
