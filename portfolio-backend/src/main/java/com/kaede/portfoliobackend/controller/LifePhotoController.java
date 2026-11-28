package com.kaede.portfoliobackend.controller;

import com.kaede.portfoliobackend.entity.LifePhoto;
import com.kaede.portfoliobackend.service.CosStorageService;
import com.kaede.portfoliobackend.service.LifePhotoService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/life-photos")
public class LifePhotoController {
    private final LifePhotoService service;

    public LifePhotoController(LifePhotoService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<List<LifePhoto>> list() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.listPhotos());
    }

    @GetMapping("/admin/status")
    public ResponseEntity<CosStorageService.StorageStatus> status() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.storageStatus());
    }

    @PostMapping("/admin/upload")
    public ResponseEntity<LifePhoto> upload(
            @RequestParam("image") MultipartFile image,
            @RequestParam(value = "thumb", required = false) MultipartFile thumb,
            @RequestParam(value = "caption", required = false) String caption,
            @RequestParam(value = "location", required = false) String location,
            @RequestParam(value = "tag", required = false) String tag,
            @RequestParam(value = "takenDate", required = false) String takenDate,
            @RequestParam(value = "pinned", defaultValue = "false") boolean pinned,
            @RequestParam(value = "width", required = false) Integer width,
            @RequestParam(value = "height", required = false) Integer height
    ) {
        LifePhoto saved = service.uploadPhoto(image, thumb, caption, location, tag, takenDate, pinned, width, height);
        return ResponseEntity.status(201).body(saved);
    }

    @PostMapping("/admin/link")
    public ResponseEntity<LifePhoto> createFromLink(@RequestBody LifePhotoService.CreateLinkInput input) {
        return ResponseEntity.status(201).body(service.createFromLink(input));
    }

    @PutMapping("/admin/{id}")
    public LifePhoto update(@PathVariable Long id, @RequestBody LifePhotoService.UpdateInput input) {
        return service.updatePhoto(id, input);
    }

    @DeleteMapping("/admin/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.deletePhoto(id);
        return ResponseEntity.noContent().build();
    }
}
