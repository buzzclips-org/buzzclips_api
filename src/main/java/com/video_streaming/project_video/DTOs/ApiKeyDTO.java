package com.video_streaming.project_video.DTOs;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.video_streaming.project_video.Enums.ApiKeyScope;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiKeyDTO {
    private Long id;
    private String name;
    private String keyPrefix;
    /** Full key: only set in the response to creation, never stored or returned again. */
    private String key;
    private List<ApiKeyScope> scopes;
    private Instant createdAt;
    private Instant expiresAt;
    private Instant lastUsedAt;
}
