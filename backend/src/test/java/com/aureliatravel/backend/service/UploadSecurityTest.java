package com.aureliatravel.backend.service;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** NS-23: uploads are typed by content, stored under server-chosen paths, and hotel media is manager-only. */
class UploadSecurityTest {

    // Not configured for Supabase: the service returns the would-be object path without uploading.
    private final SupabaseStorageService storage =
            new SupabaseStorageService(RestClient.builder().build(), "", "", "aurelia-media");
    private final AuthUserPrincipal traveller = new AuthUserPrincipal(7L, "t@example.com", "USER", "T", "T");
    private final AuthUserPrincipal manager = new AuthUserPrincipal(50L, "m@example.com", "HOTEL_MANAGER", "M", "M");

    private static byte[] png() {
        byte[] b = new byte[64];
        byte[] magic = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        System.arraycopy(magic, 0, b, 0, magic.length);
        return b;
    }

    private static byte[] jpeg() {
        byte[] b = new byte[64];
        b[0] = (byte) 0xFF; b[1] = (byte) 0xD8; b[2] = (byte) 0xFF;
        return b;
    }

    private static HttpStatus status(Runnable call) {
        return HttpStatus.valueOf(assertThrows(ResponseStatusException.class, call::run).getStatusCode().value());
    }

    @Test
    void htmlDisguisedAsAnImageIsRejected() {
        MockMultipartFile fake = new MockMultipartFile("file", "photo.jpg", "image/jpeg",
                "<html><script>alert(1)</script></html>".getBytes());
        assertEquals(HttpStatus.BAD_REQUEST, status(() -> {
            try { storage.uploadMedia(fake, "avatars", traveller); } catch (java.io.IOException e) { throw new RuntimeException(e); }
        }));
    }

    @Test
    void realImageGetsItsTypeFromContentNotFromTheClient() throws Exception {
        // Claimed to be an SVG named .svg, but the bytes are a PNG: stored as .png.
        MockMultipartFile file = new MockMultipartFile("file", "x.svg", "image/svg+xml", png());
        Map<String, Object> res = storage.uploadMedia(file, null, traveller);
        String path = String.valueOf(res.get("path"));
        assertTrue(path.startsWith("avatars/7/"), path);
        assertTrue(path.endsWith(".png"), path);
    }

    @Test
    void clientCannotChooseTheStoragePath() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "../../evil.jpg", "image/jpeg", jpeg());
        assertEquals(HttpStatus.BAD_REQUEST, status(() -> {
            try { storage.uploadMedia(file, "hotels/../avatars/1", manager); } catch (java.io.IOException e) { throw new RuntimeException(e); }
        }));
        String path = String.valueOf(storage.uploadMedia(file, "rooms", manager).get("path"));
        assertTrue(path.matches("rooms/50/[0-9a-f-]{36}\\.jpg"), path);
        assertFalse(path.contains("evil"));
    }

    @Test
    void travellersCannotUploadHotelMedia() {
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", jpeg());
        assertEquals(HttpStatus.FORBIDDEN, status(() -> {
            try { storage.uploadMedia(file, "hotels", traveller); } catch (java.io.IOException e) { throw new RuntimeException(e); }
        }));
    }

    @Test
    void anonymousAndOversizedUploadsAreRejected() {
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", jpeg());
        assertEquals(HttpStatus.UNAUTHORIZED, status(() -> {
            try { storage.uploadMedia(file, "avatars", null); } catch (java.io.IOException e) { throw new RuntimeException(e); }
        }));
        byte[] big = Arrays.copyOf(jpeg(), 5 * 1024 * 1024 + 1);
        MockMultipartFile huge = new MockMultipartFile("file", "big.jpg", "image/jpeg", big);
        assertEquals(HttpStatus.CONTENT_TOO_LARGE, status(() -> {
            try { storage.uploadMedia(huge, "avatars", traveller); } catch (java.io.IOException e) { throw new RuntimeException(e); }
        }));
    }

    @Test
    void magicByteDetection() {
        assertEquals(SupabaseStorageService.ImageType.PNG, SupabaseStorageService.ImageType.sniff(png()));
        assertEquals(SupabaseStorageService.ImageType.JPEG, SupabaseStorageService.ImageType.sniff(jpeg()));
        byte[] webp = new byte[16];
        System.arraycopy("RIFF\0\0\0\0WEBP".getBytes(), 0, webp, 0, 12);
        assertEquals(SupabaseStorageService.ImageType.WEBP, SupabaseStorageService.ImageType.sniff(webp));
        byte[] avif = new byte[16];
        System.arraycopy("\0\0\0\u0020ftypavif".getBytes(), 0, avif, 0, 12);
        assertEquals(SupabaseStorageService.ImageType.AVIF, SupabaseStorageService.ImageType.sniff(avif));
        assertNull(SupabaseStorageService.ImageType.sniff("<svg></svg>xxxx".getBytes()));
        assertNull(SupabaseStorageService.ImageType.sniff(new byte[3]));
    }
}
