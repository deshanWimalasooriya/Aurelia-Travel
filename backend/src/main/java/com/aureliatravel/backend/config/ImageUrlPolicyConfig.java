package com.aureliatravel.backend.config;

import com.aureliatravel.backend.security.ImageUrlPolicy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/** Builds the image URL allow-list: defaults, the Supabase Storage host, and ALLOWED_IMAGE_HOSTS. */
@Configuration
public class ImageUrlPolicyConfig {

    @Bean
    public ImageUrlPolicy imageUrlPolicy(
            @Value("${aurelia.images.allowed-hosts:}") String extraHosts,
            @Value("${aurelia.supabase.url:}") String supabaseUrl
    ) {
        Set<String> hosts = new LinkedHashSet<>(ImageUrlPolicy.DEFAULT_HOSTS);
        Arrays.stream(extraHosts.split(",")).map(String::trim).filter(h -> !h.isEmpty()).forEach(hosts::add);
        if (supabaseUrl != null && !supabaseUrl.isBlank()) {
            try {
                String host = URI.create(supabaseUrl.trim()).getHost();
                if (host != null) hosts.add(host);
            } catch (IllegalArgumentException ignored) {
                // A malformed SUPABASE_URL just doesn't add a host.
            }
        }
        return new ImageUrlPolicy(hosts);
    }
}
