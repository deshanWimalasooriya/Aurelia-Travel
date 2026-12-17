package com.aureliatravel.backend.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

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
    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "image/jpeg", "image/jpg", "image/png", "image/webp", "image/avif"
    );
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            ".jpg", ".jpeg", ".png", ".webp", ".avif"
    );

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

    public Map<String, Object> uploadMedia(MultipartFile file, String folder) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file cannot be empty");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("Image exceeds maximum allowed size of 5 MB");
        }

        String original = file.getOriginalFilename() != null ? file.getOriginalFilename() : "upload.jpg";
        int dotIdx = original.lastIndexOf('.');
        String extension = dotIdx >= 0 ? original.substring(dotIdx).toLowerCase(Locale.ROOT) : "";
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException(
                    "Unsupported file extension '" + extension + "'. Allowed image formats: jpg, jpeg, png, webp, avif"
            );
        }

        String rawMime = file.getContentType();
        String normalizedMime = rawMime == null ? "" : rawMime.split(";")[0].trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_MIME_TYPES.contains(normalizedMime)) {
            throw new IllegalArgumentException(
                    "Unsupported image MIME type '" + rawMime + "'. SVG, HTML, and script uploads are rejected"
            );
        }

        String safeName = original.replaceAll("[^a-zA-Z0-9._-]", "_");
        String prefix = (folder == null || folder.isBlank()) ? "general" : folder.replaceAll("[^a-zA-Z0-9/_-]", "");
        String objectPath = prefix + "/" + UUID.randomUUID() + "-" + safeName;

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
        MediaType contentType = file.getContentType() != null
                ? MediaType.parseMediaType(file.getContentType())
                : MediaType.APPLICATION_OCTET_STREAM;

        restClient.post()
                .uri(uploadUrl)
                .header("Authorization", "Bearer " + serviceRoleKey)
                .header("apikey", serviceRoleKey)
                .header("x-upsert", "true")
                .contentType(contentType)
                .body(file.getBytes())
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
}
