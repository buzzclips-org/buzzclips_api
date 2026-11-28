package com.video_streaming.project_video.Entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * Personal API key for MCP access. Only the SHA-256 hash of the key is stored.
 */
@Entity
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Table(
        name = "api_key",
        indexes = {
                @Index(name = "idx_api_key_user", columnList = "user_id")
        },
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_api_key_hash", columnNames = "key_hash")
        }
)
public class ApiKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "api_key_id")
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    /** First characters of the key, safe to display (e.g. bzk_AbCd1234). */
    @Column(name = "key_prefix", nullable = false, length = 20)
    private String keyPrefix;

    /** Hex SHA-256 of the full key. */
    @Column(name = "key_hash", nullable = false, length = 64)
    private String keyHash;

    /** Comma-separated ApiKeyScope names. */
    @Column(name = "scopes", nullable = false, length = 100)
    private String scopes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;
}
