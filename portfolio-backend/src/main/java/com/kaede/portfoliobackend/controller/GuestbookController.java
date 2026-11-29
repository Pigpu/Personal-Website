package com.kaede.portfoliobackend.controller;

import com.kaede.portfoliobackend.service.GuestbookService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/guestbook")
public class GuestbookController {
    private final GuestbookService service;

    public GuestbookController(GuestbookService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<GuestbookService.GuestbookSnapshot> getGuestbook() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.getSnapshot());
    }

    @PostMapping("/check-in")
    public ResponseEntity<GuestbookService.CheckInResult> checkIn() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.checkIn());
    }

    @PostMapping("/messages")
    public ResponseEntity<GuestbookService.MessageView> createMessage(
            Authentication authentication,
            @RequestBody(required = false) GuestbookService.CreateMessageInput input
    ) {
        String username = requireAuthenticatedUsername(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(service.createMessage(username, input));
    }

    @DeleteMapping("/messages/{id}")
    public ResponseEntity<Void> deleteMessage(Authentication authentication, @PathVariable Long id) {
        String username = requireAuthenticatedUsername(authentication);
        service.deleteMessage(username, id);
        return ResponseEntity.noContent().build();
    }

    private static String requireAuthenticatedUsername(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getName() == null
                || "anonymousUser".equals(authentication.getName())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        return authentication.getName();
    }
}
