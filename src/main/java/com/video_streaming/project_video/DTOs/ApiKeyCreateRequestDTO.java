package com.video_streaming.project_video.DTOs;

import com.video_streaming.project_video.Enums.ApiKeyScope;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ApiKeyCreateRequestDTO {
    private String name;
    /** Defaults to [READ] when omitted. */
    private List<ApiKeyScope> scopes;
    /** Defaults to 90, max 365. */
    private Integer expiresInDays;
}
