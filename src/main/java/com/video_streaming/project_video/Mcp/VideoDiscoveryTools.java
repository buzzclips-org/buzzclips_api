package com.video_streaming.project_video.Mcp;

import com.video_streaming.project_video.DTOs.VideoDTO;
import com.video_streaming.project_video.Enums.VideoCategory;
import com.video_streaming.project_video.Service.DiscoveryService;
import com.video_streaming.project_video.Service.VideoService;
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
public class VideoDiscoveryTools {

    private static final Sort NEWEST_FIRST = Sort.by("videoId").descending();

    private final VideoService videoService;
    private final DiscoveryService discoveryService;

    @Tool(name = "search_videos", description = "Search public BuzzClips videos by text, categories and tags. Returns a page of videos, newest first.")
    public Map<String, Object> searchVideos(
            @ToolParam(required = false, description = "Free-text query matched against title, description and tags") String query,
            @ToolParam(required = false, description = "Categories to filter by, e.g. TECH, EDUCATION, GAMING, MUSIC") List<VideoCategory> categories,
            @ToolParam(required = false, description = "Tags to filter by") List<String> tags,
            @ToolParam(required = false, description = "Zero-based page number (default 0)") Integer page,
            @ToolParam(required = false, description = "Page size, max 25 (default 10)") Integer size) {
        McpScopes.require(ApiKeyScope.READ);
        return McpSupport.page(videoService.searchVideos(query, categories, tags, McpSupport.pageable(page, size, NEWEST_FIRST)));
    }

    @Tool(name = "list_latest_videos", description = "List the latest public, fully processed BuzzClips videos.")
    public Map<String, Object> listLatestVideos(
            @ToolParam(required = false, description = "Zero-based page number (default 0)") Integer page,
            @ToolParam(required = false, description = "Page size, max 25 (default 10)") Integer size) {
        McpScopes.require(ApiKeyScope.READ);
        return McpSupport.page(videoService.getAllVideos(McpSupport.pageable(page, size, NEWEST_FIRST)));
    }

    @Tool(name = "get_trending_videos", description = "List currently trending BuzzClips videos.")
    public Map<String, Object> getTrendingVideos(
            @ToolParam(required = false, description = "Zero-based page number (default 0)") Integer page,
            @ToolParam(required = false, description = "Page size, max 25 (default 10)") Integer size) {
        McpScopes.require(ApiKeyScope.READ);
        return McpSupport.page(discoveryService.getTrendingVideos(McpSupport.pageable(page, size)));
    }

    @Tool(name = "get_related_videos", description = "List videos related to a given video.")
    public Map<String, Object> getRelatedVideos(
            @ToolParam(description = "Video id") Long videoId,
            @ToolParam(required = false, description = "Zero-based page number (default 0)") Integer page,
            @ToolParam(required = false, description = "Page size, max 25 (default 10)") Integer size) {
        McpScopes.require(ApiKeyScope.READ);
        return McpSupport.page(discoveryService.getRelatedVideos(videoId, McpSupport.pageable(page, size)));
    }

    @Tool(name = "get_video", description = "Get full details of a video by its numeric id, including title, uploader, stats and HLS stream URL.")
    public VideoDTO getVideo(@ToolParam(description = "Video id") Long videoId) {
        McpScopes.require(ApiKeyScope.READ);
        return videoService.viewVideo(videoId);
    }

    @Tool(name = "get_video_by_slug", description = "Get full details of a video by its URL slug.")
    public VideoDTO getVideoBySlug(@ToolParam(description = "Video slug as used in the watch URL") String slug) {
        McpScopes.require(ApiKeyScope.READ);
        return videoService.viewVideoBySlug(slug);
    }

    @Tool(name = "list_channel_videos", description = "List videos uploaded by a specific user/channel.")
    public Map<String, Object> listChannelVideos(
            @ToolParam(description = "Uploader's user id") String userId,
            @ToolParam(required = false, description = "Zero-based page number (default 0)") Integer page,
            @ToolParam(required = false, description = "Page size, max 25 (default 10)") Integer size) {
        McpScopes.require(ApiKeyScope.READ);
        return McpSupport.page(videoService.getVideosByUserId(userId, McpSupport.pageable(page, size, NEWEST_FIRST)));
    }

    @Tool(name = "get_search_suggestions", description = "Autocomplete search suggestions for a query prefix.")
    public List<String> getSearchSuggestions(
            @ToolParam(description = "Query prefix") String prefix,
            @ToolParam(required = false, description = "Max suggestions, up to 20 (default 10)") Integer limit) {
        McpScopes.require(ApiKeyScope.READ);
        int safeLimit = limit == null || limit < 1 ? 10 : Math.min(limit, 20);
        return discoveryService.getSearchSuggestions(prefix, safeLimit);
    }
}
