package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.SupabaseStorageService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

@RestController
@RequestMapping("/api/upload")
public class UploadController {

    private final SupabaseStorageService storageService;

    public UploadController(SupabaseStorageService storageService) {
        this.storageService = storageService;
    }

    /** Accepts the file as "file" or "image" (the profile page sends "image"). */
    @PostMapping
    public Map<String, Object> upload(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "image", required = false) MultipartFile image,
            @RequestParam(value = "folder", required = false) String folder,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) throws IOException {
        return storageService.uploadMedia(file != null ? file : image, folder, principal);
    }
}
