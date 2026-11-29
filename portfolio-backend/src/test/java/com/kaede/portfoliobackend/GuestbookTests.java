package com.kaede.portfoliobackend;

import com.kaede.portfoliobackend.config.JwtAuthenticationFilter;
import com.kaede.portfoliobackend.config.SecurityConfig;
import com.kaede.portfoliobackend.controller.GuestbookController;
import com.kaede.portfoliobackend.entity.GuestbookMessage;
import com.kaede.portfoliobackend.entity.User;
import com.kaede.portfoliobackend.repository.GuestbookCounterRepository;
import com.kaede.portfoliobackend.repository.GuestbookMessageRepository;
import com.kaede.portfoliobackend.repository.UserRepository;
import com.kaede.portfoliobackend.service.GuestbookService;
import com.kaede.portfoliobackend.utils.JwtUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GuestbookUnitTests {
    @Test
    void normalizeContentEnforcesNonEmptyAnd100CodePointLimit() {
        assertEquals("到此一游\n加油", GuestbookService.normalizeContent("  到此一游\r\n加油  "));
        assertEquals("枫".repeat(100), GuestbookService.normalizeContent("枫".repeat(100)));
        assertEquals("🎵".repeat(100), GuestbookService.normalizeContent("🎵".repeat(100)));
        assertThrows(ResponseStatusException.class, () -> GuestbookService.normalizeContent("   "));
        assertThrows(ResponseStatusException.class, () -> GuestbookService.normalizeContent("枫".repeat(101)));
    }

    @Test
    void deleteMessageAllowsAuthorAndAdminAndRejectsOtherUsers() {
        GuestbookCounterRepository counterRepo = mock(GuestbookCounterRepository.class);
        GuestbookMessageRepository msgRepo = mock(GuestbookMessageRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        GuestbookService service = new GuestbookService(counterRepo, msgRepo, userRepo);

        User author = new User();
        author.setId(10L);
        author.setUsername("yukari");
        author.setRole("ROLE_USER");

        User other = new User();
        other.setId(11L);
        other.setUsername("junpei");
        other.setRole("ROLE_USER");

        User admin = new User();
        admin.setId(1L);
        admin.setUsername("kaede");
        admin.setRole("ROLE_ADMIN");

        GuestbookMessage msg = new GuestbookMessage();
        msg.setId(99L);
        msg.setUserId(10L);
        msg.setContent("Hello!");

        when(msgRepo.findById(99L)).thenReturn(Optional.of(msg));
        when(userRepo.findByUsername("yukari")).thenReturn(Optional.of(author));
        when(userRepo.findByUsername("junpei")).thenReturn(Optional.of(other));
        when(userRepo.findByUsername("kaede")).thenReturn(Optional.of(admin));

        assertThrows(ResponseStatusException.class, () -> service.deleteMessage("junpei", 99L));
        verify(msgRepo, never()).delete(any());

        service.deleteMessage("yukari", 99L);
        service.deleteMessage("kaede", 99L);
        verify(msgRepo, times(2)).delete(msg);
    }
}

@WebMvcTest(GuestbookController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtUtils.class})
class GuestbookSecurityTests {
    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @MockitoBean GuestbookService service;

    @Test
    void visitorsCanViewGuestbookAndClickCheckInWithoutLogin() throws Exception {
        when(service.getSnapshot()).thenReturn(new GuestbookService.GuestbookSnapshot(42L, List.of()));
        when(service.checkIn()).thenReturn(new GuestbookService.CheckInResult(43L));

        mvc.perform(get("/api/guestbook"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.checkInCount").value(42));

        mvc.perform(post("/api/guestbook/check-in"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkInCount").value(43));
    }

    @Test
    void anonymousVisitorsCannotPostOrDeleteMessages() throws Exception {
        mvc.perform(post("/api/guestbook/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"hi\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/guestbook/messages/1"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void signedInUsersCanPostAndDeleteGuestbookMessages() throws Exception {
        String userToken = jwt.generateToken("yukari", "ROLE_USER");
        var view = new GuestbookService.MessageView(
                7L, 10L, "yukari", "ROLE_USER",
                "https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/avatars/2026/11/a.webp",
                "到此一游！",
                LocalDateTime.of(2026, 11, 29, 16, 30)
        );
        when(service.createMessage(eq("yukari"), any())).thenReturn(view);

        mvc.perform(post("/api/guestbook/messages")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"到此一游！\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("yukari"))
                .andExpect(jsonPath("$.avatarUrl").value(view.avatarUrl()));

        mvc.perform(delete("/api/guestbook/messages/7")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isNoContent());
    }
}
