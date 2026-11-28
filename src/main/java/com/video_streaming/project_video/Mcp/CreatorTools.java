package com.video_streaming.project_video.Mcp;

import com.video_streaming.project_video.DTOs.CreatorAnalyticsDTO;
import com.video_streaming.project_video.DTOs.VideoDTO;
import com.video_streaming.project_video.DTOs.VideoMetadataUpdateRequest;
import com.video_streaming.project_video.Enums.VideoCategory;
import com.video_streaming.project_video.Enums.VideoVisibility;
import com.video_streaming.project_video.Service.CreatorStudioService;
import com.video_streaming.project_video.Service.VideoService;
import com.video_streaming.project_video.Utils.SecurityUtils;
import com.video_streaming.project_video.Enums.ApiKeyScope;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class CreatorTools {

    private final CreatorStudioService creatorStudioService;
    private final VideoService videoService;
    private final McpRateLimiter rateLimiter;

    @Tool(name = "get_my_channel_analytics", description = "Get creator analytics (views, likes, subscribers, top videos) for the signed-in user's channel.")
    public CreatorAnalyticsDTO getMyAnalytics() {
        McpScopes.require(ApiKeyScope.READ);
        return creatorStudioService.getCreatorAnalytics(SecurityUtils.getCurrentUserId());
    }

    @Tool(name = "list_my_videos", description = "List videos uploaded by the signed-in user.")
    public Map<String, Object> listMyVideos(
            @ToolParam(required = false, description = "Zero-based page number (default 0)") Integer page,
            @ToolParam(required = false, description = "Page size, max 25 (default 10)") Integer size) {
        McpScopes.require(ApiKeyScope.READ);
        String userId = SecurityUtils.getCurrentUserId();
        return McpSupport.page(videoService.getVideosByUserId(userId,
                McpSupport.pageable(page, size, Sort.by("videoId").descending())));
    }

    @Tool(name = "update_video_metadata", description = "WRITE ACTION: update title, description, tags, category or visibility of one of the signed-in user's own videos. Omitted fields are left unchanged.")
    public VideoDTO updateVideoMetadata(
            @ToolParam(description = "Video id") Long videoId,
            @ToolParam(required = false, description = "New title") String title,
            @ToolParam(required = false, description = "New description") String description,
            @ToolParam(required = false, description = "New tags (replaces existing)") List<String> tags,
            @ToolParam(required = false, description = "New category") VideoCategory category,
            @ToolParam(required = false, description = "New visibility: PUBLIC, UNLISTED or PRIVATE") VideoVisibility visibility) {
        McpScopes.require(ApiKeyScope.WRITE);
        String userId = SecurityUtils.getCurrentUserId();
        rateLimiter.check(McpRateLimiter.Tier.WRITES, userId);
        VideoMetadataUpdateRequest request = new VideoMetadataUpdateRequest(title, description, tags, category, visibility);
        return videoService.updateVideoMetadata(videoId, userId, request);
    }
}
