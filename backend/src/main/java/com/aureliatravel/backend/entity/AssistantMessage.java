package com.aureliatravel.backend.entity;

import jakarta.persistence.*;

import java.time.Instant;

/** One message in a traveller's conversation with the trip assistant. */
@Entity
@Table(name = "assistant_messages")
public class AssistantMessage {

    public static final String USER = "USER";
    public static final String ASSISTANT = "ASSISTANT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false, updatable = false)
    private Long tripId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(nullable = false, updatable = false, length = 20)
    private String role;

    @Column(nullable = false, updatable = false, columnDefinition = "TEXT")
    private String content;

    @Column(updatable = false, columnDefinition = "TEXT")
    private String suggestions;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected AssistantMessage() {}

    public AssistantMessage(Long tripId, Long userId, String role, String content, String suggestions) {
        this.tripId = tripId;
        this.userId = userId;
        this.role = role;
        this.content = content;
        this.suggestions = suggestions;
    }

    public Long getId() { return id; }
    public Long getTripId() { return tripId; }
    public Long getUserId() { return userId; }
    public String getRole() { return role; }
    public String getContent() { return content; }
    public String getSuggestions() { return suggestions; }
    public Instant getCreatedAt() { return createdAt; }
}
