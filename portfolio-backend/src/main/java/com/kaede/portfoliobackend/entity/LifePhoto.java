package com.kaede.portfoliobackend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "life_photos")
@Data
public class LifePhoto {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "image_url", nullable = false, length = 2000)
    private String imageUrl;

    @Column(name = "thumb_url", nullable = false, length = 2000)
    private String thumbUrl;

    @JsonIgnore
    @Column(name = "cos_key", nullable = false, length = 500, columnDefinition = "varchar(500) not null default ''")
    private String cosKey = "";

    @JsonIgnore
    @Column(name = "thumb_cos_key", nullable = false, length = 500, columnDefinition = "varchar(500) not null default ''")
    private String thumbCosKey = "";

    @Column(nullable = false, length = 500, columnDefinition = "varchar(500) not null default ''")
    private String caption = "";

    @Column(nullable = false, length = 120, columnDefinition = "varchar(120) not null default ''")
    private String location = "";

    @Column(nullable = false, length = 60, columnDefinition = "varchar(60) not null default ''")
    private String tag = "";

    @Column(name = "taken_date")
    private LocalDate takenDate;

    @Column(nullable = false, columnDefinition = "boolean not null default false")
    private boolean pinned = false;

    private Integer width;

    private Integer height;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void prePersist() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (cosKey == null) cosKey = "";
        if (thumbCosKey == null) thumbCosKey = "";
        if (caption == null) caption = "";
        if (location == null) location = "";
        if (tag == null) tag = "";
    }
}
