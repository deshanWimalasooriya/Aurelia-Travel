package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.service.SupabaseStorageService;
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

    @PostMapping
    public Map<String, Object> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "hotels") String folder
    ) throws IOException {
        return storageService.uploadMedia(file, folder);
    }
}
