package com.video_streaming.project_video.Service;

import com.video_streaming.project_video.DTOMapper.VideoDTOMapper;
import com.video_streaming.project_video.DTOs.CompletePresignedUploadDTO;
import com.video_streaming.project_video.DTOs.PresignedUploadResponseDTO;
import com.video_streaming.project_video.DTOs.UserDTO;
import com.video_streaming.project_video.DTOs.VideoDTO;
import com.video_streaming.project_video.Entity.User;
import com.video_streaming.project_video.Entity.Video;
import com.video_streaming.project_video.Enums.VideoCategory;
import com.video_streaming.project_video.Enums.VideoStatus;
import com.video_streaming.project_video.Enums.VideoVisibility;
import com.video_streaming.project_video.Repository.CommentRepository;
import com.video_streaming.project_video.Repository.PlaylistVideoRepository;
import com.video_streaming.project_video.Repository.WatchHistoryRepository;
import com.video_streaming.project_video.Repository.VideoLikeRepository;
import com.video_streaming.project_video.Repository.VideoRepository;
import com.video_streaming.project_video.ServiceImplementation.VideoServiceImpl;
import com.video_streaming.project_video.Utils.TranscodeProgressManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.S3Utilities;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.io.IOException;
import java.net.URL;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class VideoUploadAndStreamingTest {

    private static final S3Configuration PATH_STYLE = S3Configuration.builder().pathStyleAccessEnabled(true).build();

    @Mock
    private S3Client s3Client;

    @Mock
    private S3Presigner s3Presigner;

    @Mock
    private UserService userService;

    @Mock
    private VideoRepository videoRepository;

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private PlaylistVideoRepository playlistVideoRepository;

    @Mock
    private WatchHistoryRepository watchHistoryRepository;

    @Mock
    private VideoLikeRepository videoLikeRepository;

    @Mock
    private RedisTemplate<String, VideoDTO> videoRedisTemplate;

    @Mock
    private RedisTemplate<String, Long> viewsRedisTemplate;

    @Mock
    private ViewTrackingService viewTrackingService;

    @Mock
    private EngagementService engagementService;

    @Mock
    private SenderProcessService senderProcessService;

    @Mock
    private ValueOperations<String, VideoDTO> valueOperations;

    @Mock
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private TranscodeProgressManager transcodeProgressManager;
    private VideoServiceImpl videoService;

    @BeforeEach
    void setUp() {
        transcodeProgressManager = new TranscodeProgressManager();
        videoService = new VideoServiceImpl(
                s3Client,
                s3Presigner,
                userService,
                videoRepository,
                commentRepository,
                playlistVideoRepository,
                watchHistoryRepository,
                videoLikeRepository,
                videoRedisTemplate,
                viewsRedisTemplate,
                viewTrackingService,
                engagementService,
                senderProcessService,
                transcodeProgressManager,
                jdbcTemplate
        );
        ReflectionTestUtils.setField(videoService, "bucketName", "test-bideo-bucket");
        // Real (offline) URL helper configured like S3Config's client: path-style, ap-southeast-2.
        lenient().when(s3Client.utilities()).thenReturn(S3Utilities.builder()
                .region(Region.AP_SOUTHEAST_2)
                .s3Configuration(PATH_STYLE)
                .build());
    }

    private static HeadObjectRequest head(String key) {
        return HeadObjectRequest.builder().bucket("test-bideo-bucket").key(key).build();
    }

    private static DeleteObjectRequest delete(String bucket, String key) {
        return DeleteObjectRequest.builder().bucket(bucket).key(key).build();
    }

    @Test
    void testGeneratePresignedUploadUrl() throws Exception {
        URL mockUrl = new URL("https://s3.ap-southeast-2.amazonaws.com/test-bideo-bucket/uploads/user-1/mock-presigned-url");
        PresignedPutObjectRequest presigned = mock(PresignedPutObjectRequest.class);
        when(presigned.url()).thenReturn(mockUrl);
        when(s3Presigner.presignPutObject(any(PutObjectPresignRequest.class))).thenReturn(presigned);

        PresignedUploadResponseDTO response = videoService.generatePresignedUploadUrl("epic_highlight.mp4", "video/mp4", "user-1");

        assertNotNull(response);
        assertEquals(mockUrl.toString(), response.getUploadUrl());
        assertNotNull(response.getProcessId());
        assertTrue(response.getS3Key().startsWith("uploads/user-1/"));
        assertTrue(response.getS3Key().contains("epic_highlight.mp4"));
        assertEquals(3600, response.getExpiresInSeconds());
        assertEquals("https://s3.ap-southeast-2.amazonaws.com/test-bideo-bucket/" + response.getS3Key(), response.getPublicS3Url());

        ArgumentCaptor<PutObjectPresignRequest> captor = ArgumentCaptor.forClass(PutObjectPresignRequest.class);
        verify(s3Presigner).presignPutObject(captor.capture());
        assertEquals(Duration.ofHours(1), captor.getValue().signatureDuration());
        assertEquals("test-bideo-bucket", captor.getValue().putObjectRequest().bucket());
        assertEquals(response.getS3Key(), captor.getValue().putObjectRequest().key());
        assertEquals("video/mp4", captor.getValue().putObjectRequest().contentType());
    }

    @Test
    void testPresignedUploadUrlWithRealPresigner() {
        // Offline signing with dummy credentials: checks the URL shape a browser will PUT to.
        try (S3Presigner realPresigner = S3Presigner.builder()
                .region(Region.AP_SOUTHEAST_2)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("AKIDEXAMPLE", "secret")))
                .serviceConfiguration(PATH_STYLE)
                .build()) {
            VideoServiceImpl service = new VideoServiceImpl(s3Client, realPresigner, userService, videoRepository,
                    commentRepository, playlistVideoRepository, watchHistoryRepository, videoLikeRepository,
                    videoRedisTemplate, viewsRedisTemplate, viewTrackingService, engagementService,
                    senderProcessService, transcodeProgressManager, jdbcTemplate);
            ReflectionTestUtils.setField(service, "bucketName", "buzzclips.app");

            PresignedUploadResponseDTO response = service.generatePresignedUploadUrl("clip.mp4", "video/mp4", "user-1");
            String url = response.getUploadUrl();

            assertTrue(url.startsWith("https://s3.ap-southeast-2.amazonaws.com/buzzclips.app/" + response.getS3Key() + "?"), url);
            assertTrue(url.contains("X-Amz-Expires=3600"), url);
            assertTrue(url.contains("X-Amz-SignedHeaders=content-type%3Bhost"), url);
            assertFalse(url.toLowerCase().contains("checksum"), "presigned PUT must not require a checksum: " + url);
            assertEquals("https://s3.ap-southeast-2.amazonaws.com/buzzclips.app/" + response.getS3Key(), response.getPublicS3Url());
        }
    }

    @Test
    void testCompletePresignedUpload() throws IOException {
        String s3Key = "uploads/creator-42/video_123.mp4";
        URL s3Url = new URL("https://s3.ap-southeast-2.amazonaws.com/test-bideo-bucket/" + s3Key);
        when(s3Client.headObject(head(s3Key))).thenReturn(HeadObjectResponse.builder().contentLength(1024L).build());

        UserDTO uploader = UserDTO.builder()
                .userId("creator-42")
                .username("awesome_creator")
                .fullName("Awesome Creator")
                .build();
        when(userService.getUserById("creator-42")).thenReturn(uploader);

        Video savedVideo = Video.builder()
                .videoId(101L)
                .video_title("My 4K Vlog")
                .description("Vlog in Tokyo")
                .category(VideoCategory.ENTERTAINMENT)
                .visibility(VideoVisibility.PUBLIC)
                .videoStatus(VideoStatus.PROCESSING)
                .originalVideoPath(s3Url.toString())
                .build();
        when(videoRepository.save(any(Video.class))).thenReturn(savedVideo);

        CompletePresignedUploadDTO request = CompletePresignedUploadDTO.builder()
                .s3Key(s3Key)
                .videoTitle("My 4K Vlog")
                .description("Vlog in Tokyo")
                .tags(List.of("vlog", "travel", "japan"))
                .category(VideoCategory.ENTERTAINMENT)
                .visibility(VideoVisibility.PUBLIC)
                .build();

        Long videoId = videoService.completePresignedUpload(request, "creator-42");

        assertEquals(101L, videoId);
        verify(senderProcessService).sendVideoPath(eq(s3Url.toString()), eq(101L));

        TranscodeProgressManager.TranscodeProgress progress = transcodeProgressManager.getProgress(101L);
        assertNotNull(progress);
        assertEquals("QUEUED", progress.stage());
        assertEquals(5, progress.percent());
    }

    @Test
    void testCompletePresignedUploadRejectsOversizedObject() {
        String s3Key = "uploads/creator-42/huge.mp4";
        ReflectionTestUtils.setField(videoService, "maxUploadBytes", 1024L);
        when(s3Client.headObject(head(s3Key))).thenReturn(HeadObjectResponse.builder().contentLength(4096L).build());

        CompletePresignedUploadDTO request = CompletePresignedUploadDTO.builder()
                .s3Key(s3Key)
                .videoTitle("Too big")
                .build();

        assertThrows(IllegalArgumentException.class, () -> videoService.completePresignedUpload(request, "creator-42"));
        verify(s3Client).deleteObject(delete("test-bideo-bucket", s3Key));
        verifyNoInteractions(senderProcessService);
    }

    @Test
    void testCompletePresignedUploadRejectsMissingObject() {
        String s3Key = "uploads/creator-42/missing.mp4";
        when(s3Client.headObject(head(s3Key))).thenThrow(NoSuchKeyException.builder().statusCode(404).build());

        CompletePresignedUploadDTO request = CompletePresignedUploadDTO.builder()
                .s3Key(s3Key)
                .videoTitle("Never uploaded")
                .build();

        assertThrows(IllegalStateException.class, () -> videoService.completePresignedUpload(request, "creator-42"));
        verifyNoInteractions(senderProcessService);
    }

    @Test
    void testCompletePresignedUploadRejectsOtherUsersKey() {
        CompletePresignedUploadDTO request = CompletePresignedUploadDTO.builder()
                .s3Key("uploads/someone-else/video.mp4")
                .videoTitle("Not mine")
                .build();

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> videoService.completePresignedUpload(request, "creator-42"));
        verifyNoInteractions(s3Client, senderProcessService);
    }

    @Test
    void testTranscodeProgressLifecycle() {
        Long videoId = 999L;
        SseEmitter emitter = transcodeProgressManager.subscribe(videoId);
        assertNotNull(emitter);

        transcodeProgressManager.updateProgress(videoId, "PREPARING", 10, "PROCESSING");
        assertEquals("PREPARING", transcodeProgressManager.getProgress(videoId).stage());
        assertEquals(10, transcodeProgressManager.getProgress(videoId).percent());

        transcodeProgressManager.updateProgress(videoId, "ENCODING_ABR_HLS", 50, "PROCESSING");
        assertEquals("ENCODING_ABR_HLS", transcodeProgressManager.getProgress(videoId).stage());
        assertEquals(50, transcodeProgressManager.getProgress(videoId).percent());

        transcodeProgressManager.updateProgress(videoId, "COMPLETED", 100, "COMPLETED");
        assertEquals("COMPLETED", transcodeProgressManager.getProgress(videoId).stage());
        assertEquals(100, transcodeProgressManager.getProgress(videoId).percent());
    }

    @Test
    void testStoryboardAndVttMapping() {
        Video video = Video.builder()
                .videoId(500L)
                .video_title("Action Movie")
                .storyboard_url("https://s3.amazonaws.com/test/storyboard.webp")
                .vtt_url("https://s3.amazonaws.com/test/thumbnails.vtt")
                .build();

        VideoDTOMapper mapper = new VideoDTOMapper();
        VideoDTO dto = mapper.convertEntityToDTO(video);

        assertEquals("https://s3.amazonaws.com/test/storyboard.webp", dto.getStoryboard_url());
        assertEquals("https://s3.amazonaws.com/test/thumbnails.vtt", dto.getVtt_url());

        Video entityAgain = mapper.convertDTOToEntity(dto);
        assertEquals("https://s3.amazonaws.com/test/storyboard.webp", entityAgain.getStoryboard_url());
        assertEquals("https://s3.amazonaws.com/test/thumbnails.vtt", entityAgain.getVtt_url());
    }

    @Test
    void testVideoStatusFallback() {
        Video videoWithM3u8 = new Video();
        videoWithM3u8.setM3u8Url("https://s3.amazonaws.com/bucket/hls/master.m3u8");
        videoWithM3u8.setVideoStatus(null);
        assertEquals(VideoStatus.COMPLETED, videoWithM3u8.getVideoStatus());

        Video videoWithoutM3u8 = new Video();
        videoWithoutM3u8.setM3u8Url(null);
        videoWithoutM3u8.setVideoStatus(null);
        assertEquals(VideoStatus.PENDING, videoWithoutM3u8.getVideoStatus());

        Video videoProcessing = new Video();
        videoProcessing.setVideoStatus(VideoStatus.PROCESSING);
        assertEquals(VideoStatus.PROCESSING, videoProcessing.getVideoStatus());
    }

    @Test
    void testDeleteVideoSuccess() {
        Long videoId = 777L;
        String userId = "owner-uid-123";

        User uploader = User.builder()
                .userId(userId)
                .user_name("creator_owner")
                .build();

        Video video = Video.builder()
                .videoId(videoId)
                .video_title("Video to delete")
                .slug("video-to-delete-777")
                .video_uploader(uploader)
                .originalVideoPath("https://test-bideo-bucket.s3.amazonaws.com/uploads/" + userId + "/orig.mp4")
                .thumbnail_url("https://test-bideo-bucket.s3.amazonaws.com/uploads/" + userId + "/thumb.jpg")
                .build();

        when(videoRepository.findById(videoId)).thenReturn(Optional.of(video));

        boolean result = videoService.deleteVideo(userId, videoId);

        assertTrue(result);
        verify(commentRepository).deleteByVideoId(videoId);
        verify(playlistVideoRepository).deleteByVideoId(videoId);
        verify(watchHistoryRepository).deleteByVideoId(videoId);
        verify(videoLikeRepository).deleteByVideoId(videoId);
        verify(videoRedisTemplate).delete("video:id:" + videoId);
        verify(videoRedisTemplate).delete("video:slug:video-to-delete-777");
        verify(videoRepository).delete(video);
        verify(s3Client).deleteObject(delete("test-bideo-bucket", "uploads/" + userId + "/orig.mp4"));
        verify(s3Client).deleteObject(delete("test-bideo-bucket", "uploads/" + userId + "/thumb.jpg"));
    }

    @Test
    void testDeleteVideoUnauthorized() {
        Long videoId = 777L;
        String ownerId = "owner-uid-123";
        String intruderId = "intruder-uid-456";

        User uploader = User.builder()
                .userId(ownerId)
                .user_name("creator_owner")
                .build();

        Video video = Video.builder()
                .videoId(videoId)
                .video_title("Protected video")
                .video_uploader(uploader)
                .build();

        when(videoRepository.findById(videoId)).thenReturn(Optional.of(video));

        boolean result = videoService.deleteVideo(intruderId, videoId);

        assertFalse(result);
        verify(commentRepository, never()).deleteByVideoId(any());
        verify(playlistVideoRepository, never()).deleteByVideoId(any());
        verify(watchHistoryRepository, never()).deleteByVideoId(any());
        verify(videoLikeRepository, never()).deleteByVideoId(any());
        verify(videoRepository, never()).delete(any(Video.class));
    }

    @Test
    void testDeleteVideoNotFound() {
        Long videoId = 9999L;
        when(videoRepository.findById(videoId)).thenReturn(Optional.empty());

        boolean result = videoService.deleteVideo("user-1", videoId);

        assertFalse(result);
        verify(videoRepository, never()).delete(any(Video.class));
    }
}
