package com.aureliatravel.backend.security;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
    static final int MAX_PHOTOS = 30;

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

    /**
     * Reads a photo list from a request, cover photo first. New URLs must pass the rules above;
     * URLs already stored are kept, so an old photo doesn't block an unrelated edit.
     */
    public List<String> readPhotoList(Collection<?> photos, Set<String> alreadyStored, String field) {
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        LinkedHashSet<String> others = new LinkedHashSet<>();
        for (Object photo : photos) {
            Object raw = photo;
            boolean cover = false;
            if (photo instanceof Map<?, ?> m) {
                raw = m.get("image_url") != null ? m.get("image_url") : m.get("url");
                cover = Boolean.TRUE.equals(m.get("isPrimary")) || Boolean.TRUE.equals(m.get("is_primary"));
            }
            String url = raw == null ? null : String.valueOf(raw).trim();
            if (url == null || !alreadyStored.contains(url)) {
                url = requireAllowed(url, field);
            }
            if (url != null) {
                (cover ? ordered : others).add(url);
            }
        }
        ordered.addAll(others);
        if (ordered.size() > MAX_PHOTOS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At most " + MAX_PHOTOS + " photos are allowed");
        }
        return List.copyOf(ordered);
    }

    /** Returns the URL if allowed, otherwise null (for data that should degrade, not fail). */
    public String allowedOrNull(String url) {
        return isAllowed(url) ? url.trim() : null;
    }
}
