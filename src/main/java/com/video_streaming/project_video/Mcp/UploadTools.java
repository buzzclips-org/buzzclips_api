package com.video_streaming.project_video.Mcp;

import com.video_streaming.project_video.DTOs.CompletePresignedUploadDTO;
import com.video_streaming.project_video.DTOs.PresignedUploadResponseDTO;
import com.video_streaming.project_video.DTOs.VideoDTO;
import com.video_streaming.project_video.Enums.VideoCategory;
import com.video_streaming.project_video.Enums.VideoVisibility;
import com.video_streaming.project_video.Service.VideoService;
import com.video_streaming.project_video.Utils.SecurityUtils;
import com.video_streaming.project_video.Utils.TranscodeProgressManager;
import com.video_streaming.project_video.Enums.ApiKeyScope;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Two-step video upload for MCP clients. Video bytes never pass through MCP:
 * the client PUTs the file straight to S3 using the presigned URL, like the browser does.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "buzzclips.mcp.upload-enabled", havingValue = "true", matchIfMissing = false)
public class UploadTools {

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "video/mp4", "video/quicktime", "video/webm", "video/x-matroska", "video/x-msvideo", "video/mpeg");

    private final VideoService videoService;
    private final TranscodeProgressManager transcodeProgressManager;
    private final McpRateLimiter rateLimiter;

    @Tool(name = "request_video_upload", description = """
            WRITE ACTION, step 1 of 2 for uploading a video as the signed-in user. Returns a short-lived presigned S3 URL.
            Then HTTP PUT the raw file bytes to uploadUrl with the same Content-Type header, and call complete_video_upload.""")
    public Map<String, Object> requestVideoUpload(
            @ToolParam(description = "Original file name, e.g. clip.mp4") String fileName,
            @ToolParam(description = "Video MIME type: video/mp4, video/quicktime, video/webm, video/x-matroska, video/x-msvideo or video/mpeg") String contentType) {
        McpScopes.require(ApiKeyScope.UPLOAD);
        String userId = SecurityUtils.getCurrentUserId();
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("fileName is required");
        }
        String normalizedType = contentType == null ? "" : contentType.trim().toLowerCase();
        if (!ALLOWED_CONTENT_TYPES.contains(normalizedType)) {
            throw new IllegalArgumentException("Unsupported contentType. Allowed: " + ALLOWED_CONTENT_TYPES);
        }
        rateLimiter.check(McpRateLimiter.Tier.UPLOAD, userId);

        PresignedUploadResponseDTO presigned = videoService.generatePresignedUploadUrl(fileName, normalizedType, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("uploadUrl", presigned.getUploadUrl());
        result.put("s3Key", presigned.getS3Key());
        result.put("processId", presigned.getProcessId());
        result.put("expiresInSeconds", presigned.getExpiresInSeconds());
        result.put("httpMethod", "PUT");
        result.put("requiredHeaders", Map.of("Content-Type", normalizedType));
        result.put("next", "PUT the file bytes to uploadUrl, then call complete_video_upload with s3Key and processId.");
        return result;
    }

    @Tool(name = "complete_video_upload", description = """
            WRITE ACTION, step 2 of 2: register the uploaded file as a video and queue it for transcoding.
            Only call after the PUT to uploadUrl succeeded. Defaults to PRIVATE visibility unless the user asked otherwise.""")
    public Map<String, Object> completeVideoUpload(
            @ToolParam(description = "s3Key returned by request_video_upload") String s3Key,
            @ToolParam(required = false, description = "processId returned by request_video_upload") String processId,
            @ToolParam(description = "Video title") String title,
            @ToolParam(required = false, description = "Video description") String description,
            @ToolParam(required = false, description = "Tags") List<String> tags,
            @ToolParam(required = false, description = "Category (default OTHER)") VideoCategory category,
            @ToolParam(required = false, description = "PUBLIC, UNLISTED or PRIVATE (default PRIVATE)") VideoVisibility visibility) throws IOException {
        McpScopes.require(ApiKeyScope.UPLOAD);
        String userId = SecurityUtils.getCurrentUserId();
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("title is required");
        }
        if (s3Key == null || !s3Key.startsWith("uploads/" + userId + "/")) {
            // Stricter than the REST path: MCP callers may only claim their own uploads.
            throw new IllegalArgumentException("s3Key does not belong to the signed-in user");
        }
        rateLimiter.check(McpRateLimiter.Tier.UPLOAD, userId);

        CompletePresignedUploadDTO request = CompletePresignedUploadDTO.builder()
                .s3Key(s3Key)
                .processId(processId)
                .videoTitle(title)
                .description(description)
                .tags(tags)
                .category(category != null ? category : VideoCategory.OTHER)
                .visibility(visibility != null ? visibility : VideoVisibility.PRIVATE)
                .build();
        Long videoId = videoService.completePresignedUpload(request, userId);
        return Map.of(
                "videoId", videoId,
                "message", "Upload registered and queued for transcoding. Poll get_upload_status for progress.");
    }

    @Tool(name = "get_upload_status", description = "Get processing status and transcoding progress of a video.")
    public Map<String, Object> getUploadStatus(@ToolParam(description = "Video id") Long videoId) {
        McpScopes.require(ApiKeyScope.READ);
        VideoDTO video = videoService.viewVideo(videoId);
        TranscodeProgressManager.TranscodeProgress progress = transcodeProgressManager.getProgress(videoId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("videoId", videoId);
        result.put("videoStatus", video.getVideoStatus() != null ? video.getVideoStatus().name() : "PENDING");
        result.put("stage", progress != null ? progress.stage() : "UNKNOWN");
        result.put("percent", progress != null ? progress.percent() : 0);
        result.put("m3u8Url", video.getM3u8Url() != null ? video.getM3u8Url() : "");
        return result;
    }
}
