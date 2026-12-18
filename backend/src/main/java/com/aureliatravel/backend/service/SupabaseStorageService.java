package com.aureliatravel.backend.service;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Uploads hotel/room media and artifacts directly to Supabase Storage buckets.
 */
@Service
public class SupabaseStorageService {

    private static final long MAX_FILE_BYTES = 5L * 1024 * 1024;

    private final RestClient restClient;
    private final String supabaseUrl;
    private final String serviceRoleKey;
    private final String defaultBucket;

    public SupabaseStorageService(
            @Qualifier("genericRestClient") RestClient restClient,
            @Value("${aurelia.supabase.url:}") String supabaseUrl,
            @Value("${aurelia.supabase.service-role-key:}") String serviceRoleKey,
            @Value("${aurelia.supabase.storage-bucket:aurelia-media}") String defaultBucket
    ) {
        this.restClient = restClient;
        this.supabaseUrl = supabaseUrl != null ? supabaseUrl.replaceAll("/+$", "") : "";
        this.serviceRoleKey = serviceRoleKey != null ? serviceRoleKey : "";
        this.defaultBucket = defaultBucket;
    }

    /** Where uploads may go: avatars for everyone, hotel and room media for managers and admins. */
    static final Set<String> USER_FOLDERS = Set.of("avatars");
    static final Set<String> MANAGER_FOLDERS = Set.of("hotels", "rooms");

    /**
     * NS-23: the file type is decided by the file's first bytes, not by the client's MIME type or
     * name; the storage path is built by the server from the folder kind and the caller's id; and
     * existing objects are never overwritten.
     */
    public Map<String, Object> uploadMedia(MultipartFile file, String folder, AuthUserPrincipal principal) throws IOException {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Login required");
        }
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uploaded file cannot be empty");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "Image exceeds maximum allowed size of 5 MB");
        }

        String kind = folder == null || folder.isBlank() ? "avatars" : folder.trim().toLowerCase(Locale.ROOT);
        if (MANAGER_FOLDERS.contains(kind)) {
            if (!principal.isManager()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only hotel managers can upload hotel media");
            }
        } else if (!USER_FOLDERS.contains(kind)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown upload folder");
        }

        byte[] bytes = file.getBytes();
        ImageType type = ImageType.sniff(bytes);
        if (type == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unsupported file. Allowed image formats: jpg, png, webp, avif");
        }

        String objectPath = kind + "/" + principal.getId() + "/" + UUID.randomUUID() + type.extension;

        if (supabaseUrl.isBlank() || serviceRoleKey.isBlank()) {
            // Safe placeholder fallback when Supabase Storage credentials are not configured locally
            return Map.of(
                    "success", true,
                    "storageProvider", "local-placeholder",
                    "path", objectPath,
                    "url", "https://images.unsplash.com/photo-1566073771259-6a8506099945?w=1000"
            );
        }

        String uploadUrl = String.format("%s/storage/v1/object/%s/%s", supabaseUrl, defaultBucket, objectPath);
        MediaType contentType = MediaType.parseMediaType(type.mime);

        restClient.post()
                .uri(uploadUrl)
                .header("Authorization", "Bearer " + serviceRoleKey)
                .header("apikey", serviceRoleKey)
                .header("x-upsert", "false")
                .contentType(contentType)
                .body(bytes)
                .retrieve()
                .toBodilessEntity();

        String publicUrl = String.format("%s/storage/v1/object/public/%s/%s", supabaseUrl, defaultBucket, objectPath);
        return Map.of(
                "success", true,
                "storageProvider", "supabase-storage",
                "bucket", defaultBucket,
                "path", objectPath,
                "url", publicUrl
        );
    }

    /** Image formats recognised from their leading "magic" bytes. */
    enum ImageType {
        JPEG("image/jpeg", ".jpg"),
        PNG("image/png", ".png"),
        WEBP("image/webp", ".webp"),
        AVIF("image/avif", ".avif");

        final String mime;
        final String extension;

        ImageType(String mime, String extension) {
            this.mime = mime;
            this.extension = extension;
        }

        static ImageType sniff(byte[] b) {
            if (b == null || b.length < 12) {
                return null;
            }
            if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
                return JPEG;
            }
            if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                    && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
                return PNG;
            }
            if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                    && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
                return WEBP;
            }
            if (b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p' && b[8] == 'a' && b[9] == 'v'
                    && b[10] == 'i' && (b[11] == 'f' || b[11] == 's')) {
                return AVIF;
            }
            return null;
        }
    }
}
