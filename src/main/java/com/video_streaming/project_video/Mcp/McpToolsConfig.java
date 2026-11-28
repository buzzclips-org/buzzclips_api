package com.video_streaming.project_video.Mcp;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * Registers BuzzClips tools with the Spring AI MCP server (served at /api/mcp, see application.properties).
 * Authentication is handled by FirebaseTokenFilter: /api/mcp is not whitelisted, so every call needs a Firebase ID token.
 */
@Configuration
public class McpToolsConfig {

    @Bean
    public ToolCallbackProvider buzzclipsTools(VideoDiscoveryTools videoDiscoveryTools,
                                               CommentTools commentTools,
                                               EngagementTools engagementTools,
                                               PlaylistTools playlistTools,
                                               CreatorTools creatorTools,
                                               ObjectProvider<UploadTools> uploadTools) {
        List<Object> tools = new ArrayList<>(List.of(
                videoDiscoveryTools, commentTools, engagementTools, playlistTools, creatorTools));
        uploadTools.ifAvailable(tools::add);
        return MethodToolCallbackProvider.builder().toolObjects(tools.toArray()).build();
    }
}
