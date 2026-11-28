package com.video_streaming.project_video.ServiceImplementation;

import com.video_streaming.project_video.DTOs.ApiKeyCreateRequestDTO;
import com.video_streaming.project_video.DTOs.ApiKeyDTO;
import com.video_streaming.project_video.Entity.ApiKey;
import com.video_streaming.project_video.Enums.ApiKeyScope;
import com.video_streaming.project_video.Repository.ApiKeyRepository;
import com.video_streaming.project_video.Service.ApiKeyService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ApiKeyServiceImpl implements ApiKeyService {

    private static final Logger logger = LoggerFactory.getLogger(ApiKeyServiceImpl.class);

    static final int MAX_ACTIVE_KEYS_PER_USER = 10;
    static final int DEFAULT_EXPIRY_DAYS = 90;
    static final int MAX_EXPIRY_DAYS = 365;
    static final int MAX_NAME_LENGTH = 100;
    private static final int RANDOM_BYTES = 32;
    private static final int DISPLAY_PREFIX_LENGTH = 12;
    private static final Duration LAST_USED_WRITE_INTERVAL = Duration.ofMinutes(5);

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final ApiKeyRepository apiKeyRepository;

    @Override
    @Transactional
    public ApiKeyDTO createKey(String userId, ApiKeyCreateRequestDTO request) {
        String name = request != null && request.getName() != null ? request.getName().trim() : "";
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Key name is required");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Key name cannot exceed " + MAX_NAME_LENGTH + " characters");
        }

        int days = request.getExpiresInDays() == null ? DEFAULT_EXPIRY_DAYS : request.getExpiresInDays();
        if (days < 1 || days > MAX_EXPIRY_DAYS) {
            throw new IllegalArgumentException("expiresInDays must be between 1 and " + MAX_EXPIRY_DAYS);
        }

        Set<ApiKeyScope> scopes = EnumSet.noneOf(ApiKeyScope.class);
        if (request.getScopes() != null) {
            request.getScopes().stream().filter(s -> s != null).forEach(scopes::add);
        }
        if (scopes.isEmpty()) {
            scopes.add(ApiKeyScope.READ);
        }

        Instant now = Instant.now();
        if (apiKeyRepository.countByUserIdAndRevokedAtIsNullAndExpiresAtAfter(userId, now) >= MAX_ACTIVE_KEYS_PER_USER) {
            throw new IllegalArgumentException("You can have at most " + MAX_ACTIVE_KEYS_PER_USER
                    + " active API keys. Revoke one before creating another.");
        }

        String rawKey = generateRawKey();
        ApiKey saved = apiKeyRepository.save(ApiKey.builder()
                .userId(userId)
                .name(name)
                .keyPrefix(rawKey.substring(0, DISPLAY_PREFIX_LENGTH))
                .keyHash(hash(rawKey))
                .scopes(scopes.stream().map(Enum::name).collect(Collectors.joining(",")))
                .createdAt(now)
                .expiresAt(now.plus(Duration.ofDays(days)))
                .build());

        logger.info("User {} created API key id={} prefix={} scopes={}", userId, saved.getId(), saved.getKeyPrefix(), saved.getScopes());
        ApiKeyDTO dto = toDto(saved);
        dto.setKey(rawKey);
        return dto;
    }

    @Override
    public List<ApiKeyDTO> listKeys(String userId) {
        return apiKeyRepository.findByUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(userId).stream()
                .map(ApiKeyServiceImpl::toDto)
                .toList();
    }

    @Override
    @Transactional
    public void revokeKey(String userId, Long keyId) {
        ApiKey key = apiKeyRepository.findByIdAndUserId(keyId, userId)
                .orElseThrow(() -> new IllegalArgumentException("API key not found"));
        if (key.getRevokedAt() == null) {
            key.setRevokedAt(Instant.now());
            apiKeyRepository.save(key);
            logger.info("User {} revoked API key id={} prefix={}", userId, key.getId(), key.getKeyPrefix());
        }
    }

    @Override
    @Transactional
    public Optional<ApiKey> authenticate(String rawKey) {
        if (!ApiKeyService.looksLikeApiKey(rawKey)) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        Optional<ApiKey> match = apiKeyRepository.findByKeyHash(hash(rawKey))
                .filter(k -> k.getRevokedAt() == null)
                .filter(k -> k.getExpiresAt() != null && k.getExpiresAt().isAfter(now));

        match.ifPresent(k -> {
            if (k.getLastUsedAt() == null || k.getLastUsedAt().plus(LAST_USED_WRITE_INTERVAL).isBefore(now)) {
                apiKeyRepository.updateLastUsedAt(k.getId(), now);
                k.setLastUsedAt(now);
            }
        });
        return match;
    }

    public static Set<ApiKeyScope> parseScopes(String scopes) {
        if (scopes == null || scopes.isBlank()) {
            return EnumSet.noneOf(ApiKeyScope.class);
        }
        return Arrays.stream(scopes.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(ApiKeyScope::valueOf)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(ApiKeyScope.class)));
    }

    static String hash(String rawKey) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(rawKey.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private static String generateRawKey() {
        byte[] bytes = new byte[RANDOM_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return KEY_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static ApiKeyDTO toDto(ApiKey key) {
        return ApiKeyDTO.builder()
                .id(key.getId())
                .name(key.getName())
                .keyPrefix(key.getKeyPrefix())
                .scopes(List.copyOf(parseScopes(key.getScopes())))
                .createdAt(key.getCreatedAt())
                .expiresAt(key.getExpiresAt())
                .lastUsedAt(key.getLastUsedAt())
                .build();
    }
}
