package com.video_streaming.project_video.Service;

import com.video_streaming.project_video.DTOs.ApiKeyCreateRequestDTO;
import com.video_streaming.project_video.DTOs.ApiKeyDTO;
import com.video_streaming.project_video.Entity.ApiKey;
import com.video_streaming.project_video.Enums.ApiKeyScope;
import com.video_streaming.project_video.Repository.ApiKeyRepository;
import com.video_streaming.project_video.ServiceImplementation.ApiKeyServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ApiKeyServiceImplTest {

    @Mock
    private ApiKeyRepository repository;

    private ApiKeyServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ApiKeyServiceImpl(repository);
    }

    private static String sha256(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void createReturnsKeyOnceAndStoresOnlyHash() throws Exception {
        when(repository.countByUserIdAndRevokedAtIsNullAndExpiresAtAfter(eq("u1"), any())).thenReturn(0L);
        when(repository.save(any(ApiKey.class))).thenAnswer(inv -> {
            ApiKey k = inv.getArgument(0);
            k.setId(5L);
            return k;
        });

        ApiKeyDTO dto = service.createKey("u1", ApiKeyCreateRequestDTO.builder()
                .name("Claude Desktop").scopes(List.of(ApiKeyScope.READ, ApiKeyScope.WRITE)).build());

        assertTrue(dto.getKey().startsWith("bzk_"));
        assertTrue(dto.getKey().length() >= 40);
        assertEquals(dto.getKey().substring(0, 12), dto.getKeyPrefix());
        assertEquals(List.of(ApiKeyScope.READ, ApiKeyScope.WRITE), dto.getScopes());

        ArgumentCaptor<ApiKey> saved = ArgumentCaptor.forClass(ApiKey.class);
        verify(repository).save(saved.capture());
        assertEquals(sha256(dto.getKey()), saved.getValue().getKeyHash());
        assertNotEquals(dto.getKey(), saved.getValue().getKeyHash());
        assertEquals("READ,WRITE", saved.getValue().getScopes());
        long days = Duration.between(saved.getValue().getCreatedAt(), saved.getValue().getExpiresAt()).toDays();
        assertEquals(90, days);
    }

    @Test
    void createDefaultsToReadScope() {
        when(repository.countByUserIdAndRevokedAtIsNullAndExpiresAtAfter(eq("u1"), any())).thenReturn(0L);
        when(repository.save(any(ApiKey.class))).thenAnswer(inv -> inv.getArgument(0));

        ApiKeyDTO dto = service.createKey("u1", ApiKeyCreateRequestDTO.builder().name("k").build());

        assertEquals(List.of(ApiKeyScope.READ), dto.getScopes());
    }

    @Test
    void createValidatesNameExpiryAndLimit() {
        assertThrows(IllegalArgumentException.class, () -> service.createKey("u1", null));
        assertThrows(IllegalArgumentException.class, () -> service.createKey("u1",
                ApiKeyCreateRequestDTO.builder().name(" ").build()));
        assertThrows(IllegalArgumentException.class, () -> service.createKey("u1",
                ApiKeyCreateRequestDTO.builder().name("k").expiresInDays(366).build()));
        assertThrows(IllegalArgumentException.class, () -> service.createKey("u1",
                ApiKeyCreateRequestDTO.builder().name("k").expiresInDays(0).build()));

        when(repository.countByUserIdAndRevokedAtIsNullAndExpiresAtAfter(eq("u1"), any())).thenReturn(10L);
        assertThrows(IllegalArgumentException.class, () -> service.createKey("u1",
                ApiKeyCreateRequestDTO.builder().name("k").build()));
        verify(repository, never()).save(any());
    }

    @Test
    void listNeverExposesKeyOrHash() {
        when(repository.findByUserIdAndRevokedAtIsNullOrderByCreatedAtDesc("u1")).thenReturn(List.of(
                ApiKey.builder().id(1L).userId("u1").name("k").keyPrefix("bzk_abcdefgh").keyHash("deadbeef")
                        .scopes("READ").createdAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build()));

        ApiKeyDTO dto = service.listKeys("u1").get(0);

        assertNull(dto.getKey());
        assertEquals("bzk_abcdefgh", dto.getKeyPrefix());
    }

    @Test
    void revokeOnlyOwnKeys() {
        when(repository.findByIdAndUserId(9L, "intruder")).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.revokeKey("intruder", 9L));

        ApiKey key = ApiKey.builder().id(9L).userId("u1").build();
        when(repository.findByIdAndUserId(9L, "u1")).thenReturn(Optional.of(key));
        service.revokeKey("u1", 9L);
        assertNotNull(key.getRevokedAt());
        verify(repository).save(key);
    }

    @Test
    void authenticateRejectsRevokedExpiredUnknownAndNonKeys() throws Exception {
        assertTrue(service.authenticate("eyJhbGciOi.firebase.token").isEmpty());
        verifyNoInteractions(repository);

        String raw = "bzk_test";
        when(repository.findByKeyHash(sha256(raw))).thenReturn(Optional.of(ApiKey.builder().id(1L)
                .revokedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build()));
        assertTrue(service.authenticate(raw).isEmpty());

        when(repository.findByKeyHash(sha256(raw))).thenReturn(Optional.of(ApiKey.builder().id(1L)
                .expiresAt(Instant.now().minusSeconds(1)).build()));
        assertTrue(service.authenticate(raw).isEmpty());

        when(repository.findByKeyHash(sha256(raw))).thenReturn(Optional.empty());
        assertTrue(service.authenticate(raw).isEmpty());
        verify(repository, never()).updateLastUsedAt(anyLong(), any());
    }

    @Test
    void authenticateAcceptsValidKeyAndThrottlesLastUsedWrites() throws Exception {
        String raw = "bzk_valid";
        ApiKey key = ApiKey.builder().id(3L).userId("u1").scopes("READ")
                .expiresAt(Instant.now().plusSeconds(3600)).build();
        when(repository.findByKeyHash(sha256(raw))).thenReturn(Optional.of(key));

        assertEquals("u1", service.authenticate(raw).orElseThrow().getUserId());
        assertEquals("u1", service.authenticate(raw).orElseThrow().getUserId());

        verify(repository, times(1)).updateLastUsedAt(eq(3L), any());
    }
}
