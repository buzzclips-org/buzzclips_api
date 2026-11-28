package com.video_streaming.project_video.Mcp;

import com.video_streaming.project_video.Service.*;
import com.video_streaming.project_video.Utils.TranscodeProgressManager;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class McpToolRegistrationTest {

    @Test
    @SuppressWarnings("unchecked")
    void allToolsRegisterWithUniqueNamesAndSchemas() {
        McpRateLimiter limiter = new McpRateLimiter(mock(RateLimitingService.class));
        VideoService videoService = mock(VideoService.class);
        UploadTools uploadTools = new UploadTools(videoService, new TranscodeProgressManager(), limiter);
        ObjectProvider<UploadTools> uploadProvider = mock(ObjectProvider.class);
        doAnswer(inv -> {
            ((java.util.function.Consumer<UploadTools>) inv.getArgument(0)).accept(uploadTools);
            return null;
        }).when(uploadProvider).ifAvailable(any());

        ToolCallbackProvider provider = new McpToolsConfig().buzzclipsTools(
                new VideoDiscoveryTools(videoService, mock(DiscoveryService.class)),
                new CommentTools(mock(CommentService.class), limiter),
                new EngagementTools(mock(EngagementService.class), limiter),
                new PlaylistTools(mock(PlaylistService.class), limiter),
                new CreatorTools(mock(CreatorStudioService.class), videoService, limiter),
                uploadProvider);

        ToolCallback[] callbacks = provider.getToolCallbacks();
        Set<String> names = Arrays.stream(callbacks).map(c -> c.getToolDefinition().name()).collect(Collectors.toSet());

        assertEquals(callbacks.length, names.size(), "tool names must be unique");
        assertEquals(27, callbacks.length);
        assertTrue(names.containsAll(Set.of("search_videos", "toggle_like", "request_video_upload", "complete_video_upload")));
        for (ToolCallback callback : callbacks) {
            assertFalse(callback.getToolDefinition().description().isBlank());
            assertTrue(callback.getToolDefinition().inputSchema().contains("\"type\""));
        }
    }
}
