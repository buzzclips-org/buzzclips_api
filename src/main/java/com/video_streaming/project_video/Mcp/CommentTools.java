package com.video_streaming.project_video.Mcp;

import com.video_streaming.project_video.DTOs.CommentDTO;
import com.video_streaming.project_video.DTOs.CommentRequestDTO;
import com.video_streaming.project_video.Service.CommentService;
import com.video_streaming.project_video.Utils.SecurityUtils;
import com.video_streaming.project_video.Enums.ApiKeyScope;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class CommentTools {

    private static final int MAX_COMMENT_LENGTH = 2000;

    private final CommentService commentService;
    private final McpRateLimiter rateLimiter;

    @Tool(name = "get_comments", description = "List top-level comments on a video.")
    public Map<String, Object> getComments(
            @ToolParam(description = "Video id") Long videoId,
            @ToolParam(required = false, description = "Sort order: newest (default) or top") String sort,
            @ToolParam(required = false, description = "Zero-based page number (default 0)") Integer page,
            @ToolParam(required = false, description = "Page size, max 25 (default 10)") Integer size) {
        McpScopes.require(ApiKeyScope.READ);
        String safeSort = sort == null || sort.isBlank() ? "newest" : sort;
        return McpSupport.page(commentService.getComments(videoId, safeSort, McpSupport.pageable(page, size)));
    }

    @Tool(name = "get_comment_replies", description = "List replies to a comment.")
    public List<CommentDTO> getReplies(@ToolParam(description = "Parent comment id") Long commentId) {
        McpScopes.require(ApiKeyScope.READ);
        return commentService.getReplies(commentId);
    }

    @Tool(name = "add_comment", description = "WRITE ACTION: post a public comment (or reply) on a video as the signed-in user. Confirm the text with the user before calling.")
    public CommentDTO addComment(
            @ToolParam(description = "Video id") Long videoId,
            @ToolParam(description = "Comment text, max 2000 characters") String content,
            @ToolParam(required = false, description = "Parent comment id when replying") Long parentCommentId,
            @ToolParam(required = false, description = "Optional video timestamp in seconds the comment refers to") Integer timestampInSeconds) {
        McpScopes.require(ApiKeyScope.WRITE);
        String userId = SecurityUtils.getCurrentUserId();
        validateContent(content);
        rateLimiter.check(McpRateLimiter.Tier.COMMENTS, userId);
        CommentRequestDTO request = CommentRequestDTO.builder()
                .content(content)
                .parentCommentId(parentCommentId)
                .timestampInSeconds(timestampInSeconds)
                .build();
        return commentService.addComment(videoId, userId, request);
    }

    @Tool(name = "edit_comment", description = "WRITE ACTION: edit one of the signed-in user's own comments.")
    public CommentDTO editComment(
            @ToolParam(description = "Comment id") Long commentId,
            @ToolParam(description = "New comment text, max 2000 characters") String content) {
        McpScopes.require(ApiKeyScope.WRITE);
        String userId = SecurityUtils.getCurrentUserId();
        validateContent(content);
        rateLimiter.check(McpRateLimiter.Tier.COMMENTS, userId);
        return commentService.updateComment(commentId, userId, content);
    }

    private static void validateContent(String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("Comment content cannot be blank");
        }
        if (content.length() > MAX_COMMENT_LENGTH) {
            throw new IllegalArgumentException("Comment cannot exceed " + MAX_COMMENT_LENGTH + " characters");
        }
    }
}
