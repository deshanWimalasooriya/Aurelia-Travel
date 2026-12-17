package com.aureliatravel.backend.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

/**
 * Uploads hotel/room media and artifacts directly to Supabase Storage buckets.
 */
@Service
public class SupabaseStorageService {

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
        String original = file.getOriginalFilename() != null ? file.getOriginalFilename() : "upload.jpg";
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
