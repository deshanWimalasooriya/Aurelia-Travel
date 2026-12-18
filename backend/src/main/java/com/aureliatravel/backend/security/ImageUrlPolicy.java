package com.aureliatravel.backend.security;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Which image URLs may be stored and later shown to other users (NS-28).
 *
 * <p>Only https URLs on known image hosts are accepted. Anything else (javascript: or data: URLs,
 * plain http, tracking pixels or private network addresses on arbitrary hosts) is refused.
 */
public final class ImageUrlPolicy {

    /** Hosts the app already uses: seed data, Cloudinary uploads and Google profile pictures. */
    public static final Set<String> DEFAULT_HOSTS = Set.of(
            "images.unsplash.com", "res.cloudinary.com", "lh3.googleusercontent.com"
    );
    static final int MAX_URL_LENGTH = 2048;

    private final Set<String> allowedHosts;

    public ImageUrlPolicy(Collection<String> allowedHosts) {
        this.allowedHosts = allowedHosts.stream()
                .filter(h -> h != null && !h.isBlank())
                .map(h -> h.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    public static ImageUrlPolicy defaults() {
        return new ImageUrlPolicy(DEFAULT_HOSTS);
    }

    public Set<String> allowedHosts() {
        return allowedHosts;
    }

    public boolean isAllowed(String url) {
        if (url == null || url.isBlank() || url.length() > MAX_URL_LENGTH) {
            return false;
        }
        try {
            URI uri = new URI(url.trim());
            return "https".equalsIgnoreCase(uri.getScheme())
                    && uri.getRawUserInfo() == null
                    && uri.getHost() != null
                    && (uri.getPort() == -1 || uri.getPort() == 443)
                    && allowedHosts.contains(uri.getHost().toLowerCase(Locale.ROOT));
        } catch (Exception ex) {
            return false;
        }
    }

    /** Returns the trimmed URL, null for blank input, or throws 400 for a URL that is not allowed. */
    public String requireAllowed(String url, String field) {
        if (url == null || url.isBlank() || "null".equals(url)) {
            return null;
        }
        if (!isAllowed(url)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    field + " must be an https image URL from an approved host");
        }
        return url.trim();
    }

    /** Returns the URL if allowed, otherwise null (for data that should degrade, not fail). */
    public String allowedOrNull(String url) {
        return isAllowed(url) ? url.trim() : null;
    }
}
