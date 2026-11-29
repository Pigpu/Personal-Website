package com.kaede.portfoliobackend.controller;

import com.kaede.portfoliobackend.service.UserProfileService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/user")
public class UserProfileController {
    private final UserProfileService userProfileService;

    public UserProfileController(UserProfileService userProfileService) {
        this.userProfileService = userProfileService;
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileService.UserProfileResponse> me(Authentication authentication) {
        String username = requireAuthenticatedUsername(authentication);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(userProfileService.getProfile(username));
    }

    @PostMapping("/avatar")
    public ResponseEntity<UserProfileService.UserProfileResponse> uploadAvatar(
            Authentication authentication,
            @RequestParam("avatar") MultipartFile avatar
    ) {
        String username = requireAuthenticatedUsername(authentication);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(userProfileService.uploadAvatar(username, avatar));
    }

    @DeleteMapping("/avatar")
    public ResponseEntity<UserProfileService.UserProfileResponse> resetAvatar(Authentication authentication) {
        String username = requireAuthenticatedUsername(authentication);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(userProfileService.resetAvatar(username));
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
