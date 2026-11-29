package com.kaede.portfoliobackend;

import com.kaede.portfoliobackend.config.JwtAuthenticationFilter;
import com.kaede.portfoliobackend.config.SecurityConfig;
import com.kaede.portfoliobackend.controller.ArticleController;
import com.kaede.portfoliobackend.controller.FileController;
import com.kaede.portfoliobackend.controller.LifePhotoController;
import com.kaede.portfoliobackend.entity.Article;
import com.kaede.portfoliobackend.entity.LifePhoto;
import com.kaede.portfoliobackend.repository.ArticleRepository;
import com.kaede.portfoliobackend.repository.LifePhotoRepository;
import com.kaede.portfoliobackend.service.CosStorageService;
import com.kaede.portfoliobackend.service.LifePhotoService;
import com.kaede.portfoliobackend.utils.JwtUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LifePhotoUnitTests {
    @Test
    void cosSignatureMatchesStandardV5Format() {
        String auth = CosStorageService.buildAuthorization(
                "AKIDtest123",
                "SecretKey456",
                "PUT",
                "/photos/full/2026/11/test.webp",
                "kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com",
                1700000000L,
                1700000600L
        );
        assertTrue(auth.startsWith("q-sign-algorithm=sha1&q-ak=AKIDtest123&q-sign-time=1700000000;1700000600&q-key-time=1700000000;1700000600&q-header-list=host&q-url-param-list=&q-signature="));
        String signature = auth.substring(auth.lastIndexOf('=') + 1);
        assertEquals(40, signature.length());
        assertTrue(signature.matches("[0-9a-f]{40}"));
    }

    @Test
    void unconfiguredCosReportsFalseAndRejectsUploadGracefully() {
        CosStorageService cos = new CosStorageService("", "", "kaede-audio-1406202479", "ap-guangzhou", "", "photos");
        assertFalse(cos.isConfigured());
        assertEquals("https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/photos/full/a.webp", cos.publicUrlForKey("photos/full/a.webp"));
        assertThrows(ResponseStatusException.class, () -> cos.uploadPhotoBytes(new byte[]{1, 2, 3}, "image/webp", "full", ".webp"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/photos/full/a.webp",
            "https://cdn.shimizukaede.top/photos/b.jpg?sign=1",
            "/uploads/photos/local.png"
    })
    void acceptsValidPhotoUrls(String url) {
        assertEquals(url, LifePhotoService.normalizePhotoUrl(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "javascript:alert(1)",
            "http://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/a.webp",
            "https://user@cos.example.com/a.webp",
            "https://cos.example.com:9000/a.webp",
            "https://cos.example.com/",
            "/uploads/../secret.png"
    })
    void rejectsUnsafePhotoUrls(String url) {
        assertThrows(ResponseStatusException.class, () -> LifePhotoService.normalizePhotoUrl(url));
    }

    @Test
    void uploadSavesEntityAndDeleteCleansUpBothCosKeys() {
        LifePhotoRepository repo = mock(LifePhotoRepository.class);
        CosStorageService cos = mock(CosStorageService.class);
        LifePhotoService service = new LifePhotoService(repo, cos);

        when(cos.uploadPhotoBytes(any(), eq("image/webp"), eq("full"), eq(".webp")))
                .thenReturn(new CosStorageService.UploadedObject("photos/full/2026/11/a.webp", "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/photos/full/2026/11/a.webp"));
        when(cos.uploadPhotoBytes(any(), eq("image/webp"), eq("thumb"), eq(".webp")))
                .thenReturn(new CosStorageService.UploadedObject("photos/thumb/2026/11/a.webp", "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/photos/thumb/2026/11/a.webp"));
        when(repo.save(any(LifePhoto.class))).thenAnswer(inv -> {
            LifePhoto p = inv.getArgument(0);
            p.setId(7L);
            return p;
        });

        MockMultipartFile full = new MockMultipartFile("image", "shot.webp", "image/webp", new byte[]{1, 2, 3});
        MockMultipartFile thumb = new MockMultipartFile("thumb", "shot-thumb.webp", "image/webp", new byte[]{4, 5});

        LifePhoto saved = service.uploadPhoto(full, thumb, "德岛晚霞", "德岛", "风景", "2026-11-28", true, 1920, 1080);
        assertEquals(7L, saved.getId());
        assertEquals("德岛晚霞", saved.getCaption());
        assertEquals(LocalDate.of(2026, 11, 28), saved.getTakenDate());
        assertTrue(saved.isPinned());

        when(repo.findById(7L)).thenReturn(Optional.of(saved));
        service.deletePhoto(7L);
        verify(repo).delete(saved);
        verify(cos).deleteObjectAfterCommit("photos/full/2026/11/a.webp");
        verify(cos).deleteObjectAfterCommit("photos/thumb/2026/11/a.webp");
    }

    @Test
    void deleteManagedUrlAfterCommitWaitsForCommitAndSkipsOnRollback() {
        CosStorageService cos = spy(new CosStorageService("id", "key", "kaede-audio-1406202479", "ap-guangzhou", "", "photos"));
        doNothing().when(cos).deleteManagedUrlQuietly(any(), any());
        String songUrl = "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/listening/2026/11/song.mp3";

        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            cos.deleteManagedUrlAfterCommit(songUrl, "listening/");
            // Must NOT delete before commit (e.g. if transaction rolls back)
            verify(cos, never()).deleteManagedUrlQuietly(any(), any());
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            verify(cos, times(1)).deleteManagedUrlQuietly(songUrl, "listening/");
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void extractManagedKeyMatchesOnlyBucketUrlsUnderAllowedPrefixes() {
        CosStorageService cos = new CosStorageService("id", "key", "kaede-audio-1406202479", "ap-guangzhou", "", "photos");
        assertEquals(
                "listening/2026/11/old.mp3",
                cos.extractManagedKey("https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/listening/2026/11/old.mp3", "listening/")
        );
        assertNull(cos.extractManagedKey("https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/other/old.mp3", "listening/"));
        assertNull(cos.extractManagedKey("https://other-bucket.cos.ap-guangzhou.myqcloud.com/listening/2026/11/old.mp3", "listening/"));
        assertEquals(
                "projects/media/2026/11/song.flac",
                cos.extractManagedKey("https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/projects/media/2026/11/song.flac?sign=1", "projects/media/", "premium/")
        );
    }

    @Test
    void articleUrlsExtractionMatchesHtmlAndMarkdownForArticlesPrefixOnly() {
        String html = "<p>hello</p><img src=\"https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/articles/2026/11/one.webp\" />"
                + "\n![legacy](https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/articles/2026/11/two.png)"
                + "\n<img src=\"https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/photos/full/keep.webp\" />"
                + "\n<a href=\"https://external.example.com/articles/2026/11/ext.webp\">ext</a>";
        String cover = "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/articles/2026/11/cover.webp";

        var urls = ArticleController.extractArticleUrls(html, cover);
        assertEquals(5, urls.size());

        CosStorageService cos = new CosStorageService("id", "key", "kaede-audio-1406202479", "ap-guangzhou", "", "photos");
        List<String> articleKeys = urls.stream()
                .map(url -> cos.extractManagedKey(url, "articles/"))
                .filter(java.util.Objects::nonNull)
                .toList();
        assertEquals(List.of(
                "articles/2026/11/cover.webp",
                "articles/2026/11/one.webp",
                "articles/2026/11/two.png"
        ), articleKeys);
    }

    @Test
    void cleanupUnusedImagesDeletesOnlyUnreferencedArticleCosUrls() {
        ArticleRepository articleRepo = mock(ArticleRepository.class);
        CosStorageService cos = spy(new CosStorageService("id", "key", "kaede-audio-1406202479", "ap-guangzhou", "", "photos"));
        doNothing().when(cos).deleteManagedUrlQuietly(any(), any());

        String referencedUrl = "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/articles/2026/11/in-use.webp";
        String orphanUrl = "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/articles/2026/11/orphan.webp";
        String photoWallUrl = "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/photos/full/wall.webp";

        Article saved = new Article();
        saved.setContent("<p><img src=\"" + referencedUrl + "\" style=\"width: 60%;\" /></p>");
        when(articleRepo.findAll()).thenReturn(List.of(saved));

        ArticleController controller = new ArticleController();
        ReflectionTestUtils.setField(controller, "articleRepository", articleRepo);
        ReflectionTestUtils.setField(controller, "cosStorage", cos);

        var response = controller.cleanupUnusedImages(new ArticleController.CleanupImagesRequest(
                List.of(referencedUrl, orphanUrl, photoWallUrl, orphanUrl)
        ));
        assertEquals(1, response.getBody().get("deleted"));
        verify(cos, times(1)).deleteManagedUrlQuietly(orphanUrl, "articles/");
        verify(cos, never()).deleteManagedUrlQuietly(referencedUrl, "articles/");
        verify(cos, never()).deleteManagedUrlQuietly(photoWallUrl, "articles/");
    }

    @Test
    void createPresignedPutGeneratesSingleObjectV5PutAuthAndValidatesScope() {
        CosStorageService configured = new CosStorageService("AKIDtest", "SecretKey", "kaede-audio-1406202479", "ap-guangzhou", "", "photos");
        var presigned = configured.createPresignedPut("listening", ".mp3", "audio/mpeg");
        assertTrue(presigned.directUpload());
        assertTrue(presigned.key().startsWith("listening/"));
        assertTrue(presigned.key().endsWith(".mp3"));
        assertEquals("https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/" + presigned.key(), presigned.uploadUrl());
        assertEquals(presigned.uploadUrl(), presigned.publicUrl());
        assertTrue(presigned.authorization().startsWith("q-sign-algorithm=sha1&q-ak=AKIDtest&"));

        CosStorageService unconfigured = new CosStorageService("", "", "kaede-audio-1406202479", "ap-guangzhou", "", "photos");
        assertFalse(unconfigured.createPresignedPut("listening", ".mp3", "audio/mpeg").directUpload());

        FileController fc = new FileController();
        ReflectionTestUtils.setField(fc, "cosStorage", configured);
        var ok = fc.presignCosUpload(new FileController.CosPresignRequest("listening", "track.mp3", "audio/mpeg"));
        assertTrue(ok.getBody().directUpload());
        assertThrows(ResponseStatusException.class, () -> fc.presignCosUpload(new FileController.CosPresignRequest("listening", "evil.exe", "application/octet-stream")));
        assertThrows(ResponseStatusException.class, () -> fc.presignCosUpload(new FileController.CosPresignRequest("../secrets", "a.mp3", "audio/mpeg")));
    }
}

@WebMvcTest(LifePhotoController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtUtils.class})
class LifePhotoSecurityTests {
    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @MockitoBean LifePhotoService service;

    @Test
    void visitorsCanListPhotosWithoutLogin() throws Exception {
        when(service.listPhotos()).thenReturn(List.of());
        mvc.perform(get("/api/life-photos"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void visitorsAndRegularUsersCannotManagePhotos() throws Exception {
        mvc.perform(get("/api/life-photos/admin/status")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/life-photos/admin/1")).andExpect(status().isForbidden());

        String userToken = jwt.generateToken("reader", "ROLE_USER");
        mvc.perform(post("/api/life-photos/admin/link")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageUrl\":\"https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/photos/a.webp\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void verifiedAdminCanCheckStatusAndManagePhotos() throws Exception {
        String adminToken = jwt.generateToken("kaede", "ROLE_ADMIN");
        when(service.storageStatus()).thenReturn(new CosStorageService.StorageStatus(false, "kaede-audio-1406202479", "ap-guangzhou"));
        when(service.createFromLink(any())).thenReturn(new LifePhoto());

        mvc.perform(get("/api/life-photos/admin/status").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bucket").value("kaede-audio-1406202479"));

        mvc.perform(post("/api/life-photos/admin/link")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageUrl\":\"https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/photos/a.webp\",\"caption\":\"test\"}"))
                .andExpect(status().isCreated());

        mvc.perform(delete("/api/life-photos/admin/1").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
    }
}
