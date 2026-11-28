package com.video_streaming.project_video.Mcp;

import com.video_streaming.project_video.Service.RateLimitingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Per-user rate limits for MCP write tools.
 * RateLimitingFilter picks limits by URL path, but every MCP call arrives on /api/mcp,
 * so the same limits are enforced here per tool category.
 */
@Component
@RequiredArgsConstructor
public class McpRateLimiter {

    public enum Tier {
        UPLOAD(10, 60),
        COMMENTS(20, 60),
        REACTIONS(60, 60),
        WRITES(60, 60);

        final int maxRequests;
        final int windowSeconds;

        Tier(int maxRequests, int windowSeconds) {
            this.maxRequests = maxRequests;
            this.windowSeconds = windowSeconds;
        }
    }

    private final RateLimitingService rateLimitingService;

    public void check(Tier tier, String userId) {
        String key = "mcp-" + tier.name().toLowerCase() + ":user:" + userId;
        if (!rateLimitingService.isAllowed(key, tier.maxRequests, tier.windowSeconds)) {
            throw new IllegalStateException("Rate limit exceeded for " + tier.name().toLowerCase()
                    + ". Please retry in " + tier.windowSeconds + " seconds.");
        }
    }
}
