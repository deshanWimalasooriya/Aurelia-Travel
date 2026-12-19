package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.User;
import com.aureliatravel.backend.repository.HotelRepository;
import com.aureliatravel.backend.repository.UserRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.security.ImageUrlPolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Profile edits by the user and account management by admins.
 *
 * <p>Both read named fields only. A profile update can never reach role, status, verification,
 * 2FA, email or password, whatever the request body contains.
 */
@Service
public class UserAccountService {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]+\\.[^@\\s]{2,}$");
    private static final Pattern SHORT_CODE = Pattern.compile("^[A-Z]{2,8}$");

    private final UserRepository userRepository;
    private final HotelRepository hotelRepository;
    private final GovernanceService governanceService;
    private final PasswordEncoder passwordEncoder;
    private ImageUrlPolicy imageUrlPolicy = ImageUrlPolicy.defaults();

    public UserAccountService(
            UserRepository userRepository,
            HotelRepository hotelRepository,
            GovernanceService governanceService,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.hotelRepository = hotelRepository;
        this.governanceService = governanceService;
        this.passwordEncoder = passwordEncoder;
    }

    @Autowired(required = false)
    void setImageUrlPolicy(ImageUrlPolicy imageUrlPolicy) {
        this.imageUrlPolicy = imageUrlPolicy;
    }

    // ------------------------------------------------------------------ own profile

    @Transactional
    public User updateOwnProfile(AuthUserPrincipal principal, Map<String, Object> req) {
        User user = find(principal.getId());
        applyNames(user, req);
        applyContact(user, req);
        if (req.containsKey("dob")) user.setDateOfBirth(parseBirthDate(req.get("dob")));
        if (req.containsKey("address_line_1")) user.setAddressLine1(text(req.get("address_line_1"), 255, "Address"));
        if (req.containsKey("city")) user.setCity(text(req.get("city"), 100, "City"));
        if (req.get("currency") != null) user.setCurrency(code(req.get("currency"), "currency"));
        if (req.get("language") != null) user.setLanguage(code(req.get("language"), "language"));
        if (req.get("email_preferences") instanceof Map<?, ?> prefs) {
            if (prefs.get("promos") instanceof Boolean b) user.setEmailPromos(b);
            if (prefs.get("bookings") instanceof Boolean b) user.setEmailBookings(b);
        }
        Object avatar = req.get("avatar_url") != null ? req.get("avatar_url") : req.get("profile_image");
        if (avatar != null) {
            user.setAvatarUrl(imageUrlPolicy.requireAllowed(String.valueOf(avatar), "avatar_url"));
        }
        return userRepository.save(user);
    }

    // ------------------------------------------------------------------ admin

    @Transactional
    public User createByAdmin(Map<String, Object> req) {
        User user = new User();
        user.setEmail(requireFreeEmail(req.get("email"), null));
        String password = password(req);
        AuthService.validatePasswordPolicy(password);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setFirstName("");
        user.setLastName("");
        applyNames(user, req);
        if (user.getFirstName().isBlank()) {
            throw badRequest("First name is required");
        }
        applyContact(user, req);
        user.setRole(role(req.getOrDefault("role", "USER")));
        user.setIsVerified(true);
        return userRepository.save(user);
    }

    /** Edits an account. A new email or password signs the user out everywhere, like a role change does. */
    @Transactional
    public User updateByAdmin(Long id, Map<String, Object> req, AuthUserPrincipal admin) {
        User user = find(id);
        if (req.get("role") != null && !role(req.get("role")).equals(user.getRole())) {
            governanceService.updateUserRole(id, role(req.get("role")), admin);
        }
        applyNames(user, req);
        applyContact(user, req);
        boolean credentialsChanged = false;
        if (req.get("email") != null && !normalizeEmail(req.get("email")).equals(user.getEmail())) {
            user.setEmail(requireFreeEmail(req.get("email"), id));
            credentialsChanged = true;
        }
        if (!password(req).isEmpty()) {
            AuthService.validatePasswordPolicy(password(req));
            user.setPasswordHash(passwordEncoder.encode(password(req)));
            credentialsChanged = true;
        }
        if (credentialsChanged) {
            user.bumpTokenVersion();
        }
        return userRepository.save(user);
    }

    /**
     * Closes an account: personal data and credentials are erased, sessions are revoked and the
     * email becomes free again. The row stays so bookings and finance records remain valid.
     */
    @Transactional
    public void deleteByAdmin(Long id, AuthUserPrincipal admin) {
        if (Objects.equals(admin.getId(), id)) {
            throw badRequest("You cannot delete your own account");
        }
        User user = find(id);
        if (!hotelRepository.findByManagerIdOrderByCreatedAtDesc(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This user still manages hotels. Delete those hotels first, or ban the account instead.");
        }
        user.setEmail("deleted-" + id + "@deleted.invalid");
        user.setFirstName("Deleted");
        user.setLastName("User");
        user.setPasswordHash(null);
        user.setGoogleId(null);
        user.setTwoFactorSecret(null);
        user.setIsTwoFactorEnabled(false);
        user.setVerificationToken(null);
        user.setResetOtp(null);
        user.setPhone(null);
        user.setCountry(null);
        user.setCity(null);
        user.setAddressLine1(null);
        user.setDateOfBirth(null);
        user.setAvatarUrl(null);
        user.setIsActive(false);
        user.setDeletedAt(java.time.Instant.now());
        user.bumpTokenVersion();
        userRepository.save(user);
    }

    // ------------------------------------------------------------------ helpers

    private User find(Long id) {
        return userRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    /** Accepts first_name/last_name, or a single "username" (the profile page's Full Name field). */
    private static void applyNames(User user, Map<String, Object> req) {
        String first = text(req.get("first_name"), 100, "First name");
        String last = text(req.get("last_name"), 100, "Last name");
        if (first == null && last == null && req.get("username") != null) {
            String full = text(req.get("username"), 201, "Name");
            if (full == null) {
                throw badRequest("Name is required");
            }
            String[] parts = full.split("\\s+", 2);
            first = text(parts[0], 100, "First name");
            last = parts.length > 1 ? text(parts[1], 100, "Last name") : "";
        }
        if (first != null) user.setFirstName(first);
        if (last != null) user.setLastName(last);
    }

    private static void applyContact(User user, Map<String, Object> req) {
        if (req.containsKey("phone")) user.setPhone(text(req.get("phone"), 50, "Phone"));
        if (req.containsKey("country")) user.setCountry(text(req.get("country"), 100, "Country"));
    }

    private String requireFreeEmail(Object raw, Long ownId) {
        String email = normalizeEmail(raw);
        if (email.length() > 255 || !EMAIL.matcher(email).matches()) {
            throw badRequest("A valid email address is required");
        }
        userRepository.findByEmailAndDeletedAtIsNull(email)
                .filter(other -> !Objects.equals(other.getId(), ownId))
                .ifPresent(other -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
                });
        return email;
    }

    private static String normalizeEmail(Object raw) {
        return raw == null ? "" : String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
    }

    private static String password(Map<String, Object> req) {
        return req.get("password") == null ? "" : String.valueOf(req.get("password"));
    }

    private static String role(Object raw) {
        String role = String.valueOf(raw).trim().toUpperCase(Locale.ROOT);
        if (!GovernanceService.ASSIGNABLE_ROLES.contains(role)) {
            throw badRequest("Role must be one of USER, HOTEL_MANAGER, ADMIN");
        }
        return role;
    }

    private static String code(Object raw, String field) {
        String value = String.valueOf(raw).trim().toUpperCase(Locale.ROOT);
        if (!SHORT_CODE.matcher(value).matches()) {
            throw badRequest("Invalid " + field);
        }
        return value;
    }

    private static LocalDate parseBirthDate(Object raw) {
        String value = text(raw, 32, "Date of birth");
        if (value == null) {
            return null;
        }
        LocalDate date;
        try {
            date = LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            throw badRequest("Date of birth must be YYYY-MM-DD");
        }
        if (date.isAfter(LocalDate.now()) || date.isBefore(LocalDate.of(1900, 1, 1))) {
            throw badRequest("Date of birth is not valid");
        }
        return date;
    }

    /** Trimmed text, or null when blank; too-long values are rejected rather than cut. */
    private static String text(Object raw, int max, String field) {
        if (raw == null) {
            return null;
        }
        String value = String.valueOf(raw).trim();
        if (value.length() > max) {
            throw badRequest(field + " must be at most " + max + " characters");
        }
        return value.isEmpty() ? null : value;
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
