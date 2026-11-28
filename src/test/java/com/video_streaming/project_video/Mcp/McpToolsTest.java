package com.video_streaming.project_video.Mcp;

import com.video_streaming.project_video.DTOs.CommentDTO;
import com.video_streaming.project_video.DTOs.CommentRequestDTO;
import com.video_streaming.project_video.DTOs.CompletePresignedUploadDTO;
import com.video_streaming.project_video.DTOs.PresignedUploadResponseDTO;
import com.video_streaming.project_video.Enums.VideoCategory;
import com.video_streaming.project_video.Enums.VideoVisibility;
import com.video_streaming.project_video.Service.CommentService;
import com.video_streaming.project_video.Service.EngagementService;
import com.video_streaming.project_video.Service.RateLimitingService;
import com.video_streaming.project_video.Service.VideoService;
import com.video_streaming.project_video.Utils.TranscodeProgressManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class McpToolsTest {

    private static final String USER = "uid-123";

    @Mock private RateLimitingService rateLimitingService;
    @Mock private VideoService videoService;
    @Mock private CommentService commentService;
    @Mock private EngagementService engagementService;

    private McpRateLimiter rateLimiter;

    @BeforeEach
    void setUp() {
        rateLimiter = new McpRateLimiter(rateLimitingService);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private void signIn() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(USER, null, Collections.emptyList()));
    }

    @Test
    void pageSizeIsClamped() {
        Pageable pageable = McpSupport.pageable(-3, 500);
        assertEquals(0, pageable.getPageNumber());
        assertEquals(McpSupport.MAX_PAGE_SIZE, pageable.getPageSize());
        assertEquals(McpSupport.DEFAULT_PAGE_SIZE, McpSupport.pageable(null, null).getPageSize());
    }

    @Test
    void pageIsSerializedCompactly() {
        Map<String, Object> page = McpSupport.page(new PageImpl<>(List.of("a", "b")));
        assertEquals(List.of("a", "b"), page.get("items"));
        assertEquals(2L, page.get("totalItems"));
    }

    @Test
    void rateLimiterRejectsWhenServiceDenies() {
        when(rateLimitingService.isAllowed(eq("mcp-upload:user:" + USER), eq(10), eq(60))).thenReturn(false);
        assertThrows(IllegalStateException.class, () -> rateLimiter.check(McpRateLimiter.Tier.UPLOAD, USER));
    }

    @Test
    void writeToolsRequireSignedInUser() {
        EngagementTools tools = new EngagementTools(engagementService, rateLimiter);
        assertThrows(SecurityException.class, () -> tools.toggleLike(1L));
        verifyNoInteractions(engagementService);
    }

    @Test
    void addCommentUsesUserFromSecurityContext() {
        signIn();
        when(rateLimitingService.isAllowed(anyString(), anyInt(), anyInt())).thenReturn(true);
        when(commentService.addComment(eq(7L), eq(USER), any())).thenReturn(new CommentDTO());

        new CommentTools(commentService, rateLimiter).addComment(7L, "nice clip", null, 12);

        ArgumentCaptor<CommentRequestDTO> captor = ArgumentCaptor.forClass(CommentRequestDTO.class);
        verify(commentService).addComment(eq(7L), eq(USER), captor.capture());
        assertEquals("nice clip", captor.getValue().getContent());
        assertEquals(12, captor.getValue().getTimestampInSeconds());
    }

    @Test
    void addCommentRejectsBlankAndOversizedContent() {
        signIn();
        CommentTools tools = new CommentTools(commentService, rateLimiter);
        assertThrows(IllegalArgumentException.class, () -> tools.addComment(7L, " ", null, null));
        assertThrows(IllegalArgumentException.class, () -> tools.addComment(7L, "x".repeat(2001), null, null));
        verifyNoInteractions(commentService);
    }

    @Test
    void uploadRejectsNonVideoContentType() {
        signIn();
        UploadTools tools = new UploadTools(videoService, new TranscodeProgressManager(), rateLimiter);
        assertThrows(IllegalArgumentException.class, () -> tools.requestVideoUpload("evil.html", "text/html"));
        verifyNoInteractions(videoService);
    }

    @Test
    void uploadReturnsPresignedUrlForVideo() {
        signIn();
        when(rateLimitingService.isAllowed(anyString(), anyInt(), anyInt())).thenReturn(true);
        when(videoService.generatePresignedUploadUrl("clip.mp4", "video/mp4", USER)).thenReturn(
                PresignedUploadResponseDTO.builder().uploadUrl("https://s3/put").s3Key("uploads/" + USER + "/clip.mp4")
                        .processId("p1").expiresInSeconds(900).build());

        Map<String, Object> result = new UploadTools(videoService, new TranscodeProgressManager(), rateLimiter)
                .requestVideoUpload("clip.mp4", "Video/MP4");

        assertEquals("https://s3/put", result.get("uploadUrl"));
        assertEquals("PUT", result.get("httpMethod"));
    }

    @Test
    void completeUploadRejectsOtherUsersAndAnonymousKeys() {
        signIn();
        UploadTools tools = new UploadTools(videoService, new TranscodeProgressManager(), rateLimiter);
        assertThrows(IllegalArgumentException.class, () ->
                tools.completeVideoUpload("uploads/someone-else/a.mp4", null, "t", null, null, null, null));
        assertThrows(IllegalArgumentException.class, () ->
                tools.completeVideoUpload("uploads/anonymous/a.mp4", null, "t", null, null, null, null));
        verifyNoInteractions(videoService);
    }

    @Test
    void completeUploadDefaultsToPrivate() throws Exception {
        signIn();
        when(rateLimitingService.isAllowed(anyString(), anyInt(), anyInt())).thenReturn(true);
        when(videoService.completePresignedUpload(any(), eq(USER))).thenReturn(55L);

        Map<String, Object> result = new UploadTools(videoService, new TranscodeProgressManager(), rateLimiter)
                .completeVideoUpload("uploads/" + USER + "/a.mp4", "p1", "My clip", null, null, null, null);

        ArgumentCaptor<CompletePresignedUploadDTO> captor = ArgumentCaptor.forClass(CompletePresignedUploadDTO.class);
        verify(videoService).completePresignedUpload(captor.capture(), eq(USER));
        assertEquals(VideoVisibility.PRIVATE, captor.getValue().getVisibility());
        assertEquals(VideoCategory.OTHER, captor.getValue().getCategory());
        assertEquals(55L, result.get("videoId"));
    }

    private void signInWithApiKey(String... scopes) {
        java.util.List<org.springframework.security.core.GrantedAuthority> authorities = new java.util.ArrayList<>();
        authorities.add(new org.springframework.security.core.authority.SimpleGrantedAuthority("AUTH_API_KEY"));
        for (String scope : scopes) {
            authorities.add(new org.springframework.security.core.authority.SimpleGrantedAuthority("SCOPE_" + scope));
        }
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(USER, null, authorities));
    }

    @Test
    void readOnlyApiKeyCannotWriteOrUpload() {
        signInWithApiKey("READ");
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> new EngagementTools(engagementService, rateLimiter).toggleLike(1L));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> new UploadTools(videoService, new TranscodeProgressManager(), rateLimiter).requestVideoUpload("a.mp4", "video/mp4"));
        verifyNoInteractions(engagementService, videoService);
    }

    @Test
    void writeScopedApiKeyCanLikeButNotUpload() {
        signInWithApiKey("READ", "WRITE");
        when(rateLimitingService.isAllowed(anyString(), anyInt(), anyInt())).thenReturn(true);

        new EngagementTools(engagementService, rateLimiter).toggleLike(1L);

        verify(engagementService).toggleLike(1L, USER);
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> new UploadTools(videoService, new TranscodeProgressManager(), rateLimiter).requestVideoUpload("a.mp4", "video/mp4"));
    }

    @Test
    void firebaseSessionHasAllScopes() {
        signIn();
        when(rateLimitingService.isAllowed(anyString(), anyInt(), anyInt())).thenReturn(true);

        new EngagementTools(engagementService, rateLimiter).toggleDislike(2L);

        verify(engagementService).toggleDislike(2L, USER);
    }
}
