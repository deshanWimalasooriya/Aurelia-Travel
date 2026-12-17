package com.aureliatravel.backend.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * Authenticated user principal stored in the Spring SecurityContext.
 */
public class AuthUserPrincipal implements UserDetails {

    private final Long id;
    private final String email;
    private final String role;
    private final String firstName;
    private final String lastName;

    public AuthUserPrincipal(Long id, String email, String role, String firstName, String lastName) {
        this.id = id;
        this.email = email;
        this.role = normalizeRole(role);
        this.firstName = firstName;
        this.lastName = lastName;
    }

    public static String normalizeRole(String rawRole) {
        if (rawRole == null || rawRole.isBlank()) {
            return "USER";
        }
        String cleaned = rawRole.trim().toUpperCase().replace("-", "_");
        if (cleaned.equals("HOTELMANAGER") || cleaned.equals("MANAGER")) {
            return "HOTEL_MANAGER";
        }
        if (cleaned.equals("SUPERADMIN") || cleaned.equals("SUPER_ADMIN")) {
            return "ADMIN";
        }
        return cleaned;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getRole() {
        return role;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public boolean isAdmin() {
        return "ADMIN".equalsIgnoreCase(role);
    }

    public boolean isManager() {
        return "HOTEL_MANAGER".equalsIgnoreCase(role) || "ADMIN".equalsIgnoreCase(role);
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Override
    public String getPassword() {
        return "";
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
