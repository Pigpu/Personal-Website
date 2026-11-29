package com.kaede.portfoliobackend;

import com.kaede.portfoliobackend.config.JwtAuthenticationFilter;
import com.kaede.portfoliobackend.config.SecurityConfig;
import com.kaede.portfoliobackend.controller.UserProfileController;
import com.kaede.portfoliobackend.entity.User;
import com.kaede.portfoliobackend.repository.UserRepository;
import com.kaede.portfoliobackend.service.CosStorageService;
import com.kaede.portfoliobackend.service.UserProfileService;
import com.kaede.portfoliobackend.utils.JwtUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserProfileUnitTests {
    @Test
    void uploadAvatarSavesNewUrlAndSchedulesOldAvatarDeletionAfterCommit() {
        UserRepository repo = mock(UserRepository.class);
        CosStorageService cos = mock(CosStorageService.class);
        UserProfileService service = new UserProfileService(repo, cos);

        String oldUrl = "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/avatars/2026/11/old.webp";
        String newUrl = "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/avatars/2026/11/new.webp";

        User user = new User();
        user.setId(3L);
        user.setUsername("yukari");
        user.setRole("ROLE_USER");
        user.setAvatarUrl(oldUrl);
        user.setCreatedAt(LocalDateTime.of(2026, 11, 1, 10, 0));

        when(repo.findByUsername("yukari")).thenReturn(Optional.of(user));
        when(cos.uploadBytes(eq("avatars"), any(), eq("image/webp"), eq(".webp")))
                .thenReturn(new CosStorageService.UploadedObject("avatars/2026/11/new.webp", newUrl));
        when(repo.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.webp", "image/webp", new byte[]{1, 2, 3, 4});
        UserProfileService.UserProfileResponse result = service.uploadAvatar("yukari", file);

        assertEquals(newUrl, result.avatarUrl());
        assertEquals(3L, result.id());
        verify(cos).deleteManagedUrlAfterCommit(oldUrl, "avatars/");
    }

    @Test
    void uploadAvatarCleansUpNewCosObjectWhenDatabaseSaveFails() {
        UserRepository repo = mock(UserRepository.class);
        CosStorageService cos = mock(CosStorageService.class);
        UserProfileService service = new UserProfileService(repo, cos);

        String oldUrl = "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/avatars/2026/11/old.webp";
        String newKey = "avatars/2026/11/new.webp";
        String newUrl = "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/" + newKey;

        User user = new User();
        user.setId(4L);
        user.setUsername("junpei");
        user.setRole("ROLE_USER");
        user.setAvatarUrl(oldUrl);

        when(repo.findByUsername("junpei")).thenReturn(Optional.of(user));
        when(cos.uploadBytes(eq("avatars"), any(), eq("image/webp"), eq(".webp")))
                .thenReturn(new CosStorageService.UploadedObject(newKey, newUrl));
        when(repo.save(any(User.class))).thenThrow(new RuntimeException("DB error"));

        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.webp", "image/webp", new byte[]{1, 2, 3});
        assertThrows(RuntimeException.class, () -> service.uploadAvatar("junpei", file));

        verify(cos).deleteObjectQuietly(newKey, "avatars/");
        verify(cos, never()).deleteManagedUrlAfterCommit(any(), any());
    }

    @Test
    void resetAvatarClearsFieldAndDeletesOldAvatarAfterCommit() {
        UserRepository repo = mock(UserRepository.class);
        CosStorageService cos = mock(CosStorageService.class);
        UserProfileService service = new UserProfileService(repo, cos);

        String oldUrl = "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/avatars/2026/11/old.webp";
        User user = new User();
        user.setId(5L);
        user.setUsername("mitsuru");
        user.setRole("ROLE_USER");
        user.setAvatarUrl(oldUrl);

        when(repo.findByUsername("mitsuru")).thenReturn(Optional.of(user));
        when(repo.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserProfileService.UserProfileResponse result = service.resetAvatar("mitsuru");
        assertEquals("", result.avatarUrl());
        verify(cos).deleteManagedUrlAfterCommit(oldUrl, "avatars/");
    }
}

@WebMvcTest(UserProfileController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtUtils.class})
class UserProfileSecurityTests {
    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @MockitoBean UserProfileService service;

    @Test
    void anonymousVisitorsCannotAccessUserCenterEndpoints() throws Exception {
        mvc.perform(get("/api/user/me")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/user/avatar")).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void regularUsersCanReadProfileAndUpdateOwnAvatar() throws Exception {
        String userToken = jwt.generateToken("yukari", "ROLE_USER");
        var profile = new UserProfileService.UserProfileResponse(
                3L, "yukari", "ROLE_USER",
                "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/avatars/2026/11/a.webp",
                LocalDateTime.of(2026, 11, 29, 15, 0)
        );
        when(service.getProfile("yukari")).thenReturn(profile);
        when(service.uploadAvatar(eq("yukari"), any())).thenReturn(profile);
        when(service.resetAvatar("yukari")).thenReturn(
                new UserProfileService.UserProfileResponse(3L, "yukari", "ROLE_USER", "", profile.createdAt())
        );

        mvc.perform(get("/api/user/me").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.username").value("yukari"))
                .andExpect(jsonPath("$.avatarUrl").value(profile.avatarUrl()));

        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.webp", "image/webp", new byte[]{1, 2, 3});
        mvc.perform(multipart("/api/user/avatar").file(file).header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").value(profile.avatarUrl()));

        mvc.perform(delete("/api/user/avatar").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").value(""));
    }
}
