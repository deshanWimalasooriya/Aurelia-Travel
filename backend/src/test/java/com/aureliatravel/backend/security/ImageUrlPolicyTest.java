package com.aureliatravel.backend.security;

import com.aureliatravel.backend.config.ImageUrlPolicyConfig;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

/** NS-28: only https image URLs from approved hosts are stored. */
class ImageUrlPolicyTest {

    private final ImageUrlPolicy policy = ImageUrlPolicy.defaults();

    @Test
    void approvedHttpsImagesPass() {
        assertTrue(policy.isAllowed("https://images.unsplash.com/photo-1?w=1000"));
        assertTrue(policy.isAllowed("https://res.cloudinary.com/demo/image/upload/a.jpg"));
        assertTrue(policy.isAllowed("https://IMAGES.UNSPLASH.COM/photo-2"));
    }

    @Test
    void dangerousOrForeignUrlsAreRejected() {
        for (String bad : new String[]{
                "javascript:alert(1)",
                "data:image/svg+xml;base64,PHN2Zz4=",
                "http://images.unsplash.com/photo-1",          // not https
                "https://evil.example/tracker.gif",              // unknown host
                "https://images.unsplash.com.evil.example/x",    // look-alike host
                "https://user:pw@images.unsplash.com/x",         // credentials in URL
                "https://images.unsplash.com:8443/x",            // odd port
                "//images.unsplash.com/x",                       // scheme-relative
                "https://169.254.169.254/latest/meta-data",      // internal address
                "https://images.unsplash.com/" + "a".repeat(3000)}) {
            assertFalse(policy.isAllowed(bad), bad);
        }
    }

    @Test
    void requireAllowedThrowsAndBlankMeansClear() {
        assertThrows(ResponseStatusException.class, () -> policy.requireAllowed("https://evil.example/x.png", "avatar_url"));
        assertNull(policy.requireAllowed("", "avatar_url"));
        assertNull(policy.requireAllowed(null, "avatar_url"));
        assertNull(policy.allowedOrNull("javascript:alert(1)"));
    }

    @Test
    void configAddsSupabaseHostAndExtraHosts() {
        ImageUrlPolicy configured = new ImageUrlPolicyConfig()
                .imageUrlPolicy(" cdn.example.com , ", "https://abcd.supabase.co");
        assertTrue(configured.isAllowed("https://abcd.supabase.co/storage/v1/object/public/aurelia-media/a.png"));
        assertTrue(configured.isAllowed("https://cdn.example.com/a.png"));
        assertTrue(configured.isAllowed("https://images.unsplash.com/a"));
        assertFalse(configured.isAllowed("https://other.supabase.co/a.png"));
    }
}
