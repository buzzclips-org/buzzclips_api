package com.video_streaming.project_video.Service;

import com.video_streaming.project_video.DTOs.ApiKeyCreateRequestDTO;
import com.video_streaming.project_video.DTOs.ApiKeyDTO;
import com.video_streaming.project_video.Entity.ApiKey;

import java.util.List;
import java.util.Optional;

public interface ApiKeyService {

    String KEY_PREFIX = "bzk_";

    /** Creates a key for the user. The returned DTO is the only place the full key ever appears. */
    ApiKeyDTO createKey(String userId, ApiKeyCreateRequestDTO request);

    /** Active (not revoked) keys of the user, newest first, without secrets. */
    List<ApiKeyDTO> listKeys(String userId);

    /** Revokes one of the user's own keys. */
    void revokeKey(String userId, Long keyId);

    /** Returns the key if it exists, is not revoked and has not expired; records usage. */
    Optional<ApiKey> authenticate(String rawKey);

    static boolean looksLikeApiKey(String token) {
        return token != null && token.startsWith(KEY_PREFIX);
    }
}
