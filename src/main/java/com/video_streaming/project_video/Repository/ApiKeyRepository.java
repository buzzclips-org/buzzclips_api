package com.video_streaming.project_video.Repository;

import com.video_streaming.project_video.Entity.ApiKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ApiKeyRepository extends JpaRepository<ApiKey, Long> {

    Optional<ApiKey> findByKeyHash(String keyHash);

    Optional<ApiKey> findByIdAndUserId(Long id, String userId);

    List<ApiKey> findByUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(String userId);

    long countByUserIdAndRevokedAtIsNullAndExpiresAtAfter(String userId, Instant now);

    @Modifying
    @Query("UPDATE ApiKey k SET k.lastUsedAt = :usedAt WHERE k.id = :id")
    void updateLastUsedAt(@Param("id") Long id, @Param("usedAt") Instant usedAt);
}
