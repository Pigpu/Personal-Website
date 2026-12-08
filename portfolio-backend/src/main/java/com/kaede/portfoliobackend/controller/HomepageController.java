package com.kaede.portfoliobackend.controller;

import com.kaede.portfoliobackend.entity.HomepageInterestTag;
import com.kaede.portfoliobackend.entity.HomepageQuote;
import com.kaede.portfoliobackend.entity.HomepageListening;
import com.kaede.portfoliobackend.entity.HomepageCountdown;
import com.kaede.portfoliobackend.service.CosStorageService;
import com.kaede.portfoliobackend.service.HomepageService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;

@RestController
@RequestMapping("/api/home")
public class HomepageController {
    private final HomepageService service;
    public HomepageController(HomepageService service) { this.service = service; }

    @GetMapping
    public ResponseEntity<HomepageService.HomepageContent> getContent() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.getContent());
    }

    @GetMapping("/quote")
    public ResponseEntity<HomepageQuote> randomQuote(@RequestParam(defaultValue = "zh") String lang) {
        return service.randomQuote(lang)
                .map(value -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value))
                .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
    }

    @PutMapping("/admin/profile")
    public HomepageService.HomepageContent saveProfile(@RequestBody HomepageService.ProfileInput input) {
        return service.saveProfile(input);
    }

    @GetMapping("/admin/quotes")
    public ResponseEntity<List<HomepageQuote>> getQuotes() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.getQuotes());
    }

    @PostMapping("/admin/quotes")
    public ResponseEntity<HomepageQuote> addQuote(@RequestBody HomepageService.QuoteInput input) {
        return ResponseEntity.status(201).body(service.saveQuote(null, input));
    }

    @PutMapping("/admin/quotes/{id}")
    public HomepageQuote updateQuote(@PathVariable Long id, @RequestBody HomepageService.QuoteInput input) {
        return service.saveQuote(id, input);
    }

    @GetMapping("/admin/listening")
    public ResponseEntity<HomepageListening> getListening() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.getListening());
    }

    @PutMapping("/admin/listening")
    public HomepageListening saveListening(@RequestBody HomepageService.ListeningInput input) {
        return service.saveListening(input);
    }

    @PostMapping("/admin/listening/upload")
    public CosStorageService.UploadedObject uploadListeningAudio(@RequestParam("file") MultipartFile file) {
        return service.uploadListeningAudio(file);
    }

    @GetMapping("/countdown")
    public ResponseEntity<HomepageCountdown> getCountdown() {
        return service.getCountdown()
                .map(value -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value))
                .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
    }

    @PutMapping("/admin/countdown")
    public HomepageCountdown saveCountdown(@RequestBody HomepageService.CountdownInput input) {
        return service.saveCountdown(input);
    }

    @GetMapping("/admin/interest-tags")
    public ResponseEntity<List<HomepageInterestTag>> getInterestTags() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.getInterestTags());
    }

    @PostMapping("/admin/interest-tags")
    public ResponseEntity<HomepageInterestTag> addInterestTag(@RequestBody HomepageService.InterestTagInput input) {
        return ResponseEntity.status(201).body(service.saveInterestTag(null, input));
    }

    @PutMapping("/admin/interest-tags/{id}")
    public HomepageInterestTag updateInterestTag(@PathVariable Long id, @RequestBody HomepageService.InterestTagInput input) {
        return service.saveInterestTag(id, input);
    }

    @DeleteMapping("/admin/interest-tags/{id}")
    public ResponseEntity<Void> deleteInterestTag(@PathVariable Long id) {
        service.deleteInterestTag(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/admin/interest-tags/reorder")
    public List<HomepageInterestTag> reorderInterestTags(@RequestBody HomepageService.InterestTagReorderInput input) {
        return service.reorderInterestTags(input);
    }
}
