package com.video_streaming.project_video.Controller;

import com.video_streaming.project_video.DTOs.ApiKeyCreateRequestDTO;
import com.video_streaming.project_video.DTOs.ApiKeyDTO;
import com.video_streaming.project_video.Service.ApiKeyService;
import com.video_streaming.project_video.Utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Personal API keys for MCP clients. Requires a Firebase ID token: API keys themselves are only
 * accepted on /api/mcp, so a key can never be used to create or list other keys.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/keys")
public class ApiKeyController {

    private final ApiKeyService apiKeyService;

    @PostMapping
    public ResponseEntity<ApiKeyDTO> createKey(@RequestBody(required = false) ApiKeyCreateRequestDTO request) {
        String userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.status(HttpStatus.CREATED).body(apiKeyService.createKey(userId, request));
    }

    @GetMapping
    public ResponseEntity<List<ApiKeyDTO>> listKeys() {
        return ResponseEntity.ok(apiKeyService.listKeys(SecurityUtils.getCurrentUserId()));
    }

    @DeleteMapping("/{keyId}")
    public ResponseEntity<Void> revokeKey(@PathVariable Long keyId) {
        apiKeyService.revokeKey(SecurityUtils.getCurrentUserId(), keyId);
        return ResponseEntity.noContent().build();
    }
}
