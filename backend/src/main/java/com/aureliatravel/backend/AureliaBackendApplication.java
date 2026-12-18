package com.aureliatravel.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point for Aurelia Travel Core Hospitality API Gateway.
 */
@SpringBootApplication
@EnableScheduling
public class AureliaBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(AureliaBackendApplication.class, args);
    }
}
