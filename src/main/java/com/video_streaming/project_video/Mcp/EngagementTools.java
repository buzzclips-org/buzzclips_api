package com.video_streaming.project_video.Mcp;

import com.video_streaming.project_video.DTOs.VideoEngagementDTO;
import com.video_streaming.project_video.Service.EngagementService;
import com.video_streaming.project_video.Utils.SecurityUtils;
import com.video_streaming.project_video.Enums.ApiKeyScope;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class EngagementTools {

    private final EngagementService engagementService;
    private final McpRateLimiter rateLimiter;

    @Tool(name = "get_video_engagement", description = "Get like/dislike counts for a video and whether the signed-in user has liked or disliked it.")
    public VideoEngagementDTO getEngagement(@ToolParam(description = "Video id") Long videoId) {
        McpScopes.require(ApiKeyScope.READ);
        return engagementService.getEngagement(videoId, SecurityUtils.getCurrentUserIdOptional().orElse(null));
    }

    @Tool(name = "toggle_like", description = "WRITE ACTION: like a video as the signed-in user, or remove the like if already liked.")
    public VideoEngagementDTO toggleLike(@ToolParam(description = "Video id") Long videoId) {
        McpScopes.require(ApiKeyScope.WRITE);
        String userId = SecurityUtils.getCurrentUserId();
        rateLimiter.check(McpRateLimiter.Tier.REACTIONS, userId);
        return engagementService.toggleLike(videoId, userId);
    }

    @Tool(name = "toggle_dislike", description = "WRITE ACTION: dislike a video as the signed-in user, or remove the dislike if already disliked.")
    public VideoEngagementDTO toggleDislike(@ToolParam(description = "Video id") Long videoId) {
        McpScopes.require(ApiKeyScope.WRITE);
        String userId = SecurityUtils.getCurrentUserId();
        rateLimiter.check(McpRateLimiter.Tier.REACTIONS, userId);
        return engagementService.toggleDislike(videoId, userId);
    }
}
