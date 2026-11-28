package com.video_streaming.project_video.Mcp;

import com.video_streaming.project_video.DTOs.PlaylistDTO;
import com.video_streaming.project_video.DTOs.PlaylistDetailDTO;
import com.video_streaming.project_video.Service.PlaylistService;
import com.video_streaming.project_video.Utils.SecurityUtils;
import com.video_streaming.project_video.Enums.ApiKeyScope;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class PlaylistTools {

    private final PlaylistService playlistService;
    private final McpRateLimiter rateLimiter;

    @Tool(name = "list_my_playlists", description = "List the signed-in user's playlists.")
    public List<PlaylistDTO> listMyPlaylists() {
        McpScopes.require(ApiKeyScope.READ);
        return playlistService.getUserPlaylists(SecurityUtils.getCurrentUserId());
    }

    @Tool(name = "get_playlist", description = "Get a playlist and its videos. Private playlists are only visible to their owner.")
    public PlaylistDetailDTO getPlaylist(@ToolParam(description = "Playlist id") Long playlistId) {
        McpScopes.require(ApiKeyScope.READ);
        return playlistService.getPlaylistDetails(playlistId, SecurityUtils.getCurrentUserIdOptional().orElse(null));
    }

    @Tool(name = "create_playlist", description = "WRITE ACTION: create a playlist for the signed-in user.")
    public PlaylistDTO createPlaylist(
            @ToolParam(description = "Playlist title") String title,
            @ToolParam(required = false, description = "Playlist description") String description,
            @ToolParam(required = false, description = "PUBLIC, UNLISTED or PRIVATE (default PRIVATE)") String visibility) {
        McpScopes.require(ApiKeyScope.WRITE);
        String userId = SecurityUtils.getCurrentUserId();
        rateLimiter.check(McpRateLimiter.Tier.WRITES, userId);
        String safeVisibility = visibility == null || visibility.isBlank() ? "PRIVATE" : visibility;
        return playlistService.createPlaylist(userId, title, description, safeVisibility);
    }

    @Tool(name = "add_video_to_playlist", description = "WRITE ACTION: add a video to one of the signed-in user's playlists.")
    public PlaylistDetailDTO addVideoToPlaylist(
            @ToolParam(description = "Playlist id") Long playlistId,
            @ToolParam(description = "Video id") Long videoId) {
        McpScopes.require(ApiKeyScope.WRITE);
        String userId = SecurityUtils.getCurrentUserId();
        rateLimiter.check(McpRateLimiter.Tier.WRITES, userId);
        return playlistService.addVideoToPlaylist(playlistId, videoId, userId);
    }

    @Tool(name = "remove_video_from_playlist", description = "WRITE ACTION: remove a video from one of the signed-in user's playlists.")
    public PlaylistDetailDTO removeVideoFromPlaylist(
            @ToolParam(description = "Playlist id") Long playlistId,
            @ToolParam(description = "Video id") Long videoId) {
        McpScopes.require(ApiKeyScope.WRITE);
        String userId = SecurityUtils.getCurrentUserId();
        rateLimiter.check(McpRateLimiter.Tier.WRITES, userId);
        return playlistService.removeVideoFromPlaylist(playlistId, videoId, userId);
    }

    @Tool(name = "toggle_watch_later", description = "WRITE ACTION: add a video to the signed-in user's Watch Later list, or remove it if already there.")
    public PlaylistDetailDTO toggleWatchLater(@ToolParam(description = "Video id") Long videoId) {
        McpScopes.require(ApiKeyScope.WRITE);
        String userId = SecurityUtils.getCurrentUserId();
        rateLimiter.check(McpRateLimiter.Tier.WRITES, userId);
        return playlistService.toggleWatchLater(videoId, userId);
    }
}
