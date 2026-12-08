package com.kaede.portfoliobackend.entity;

import jakarta.persistence.*;
import lombok.Data;

@Data
@Entity
@Table(name = "homepage_translations")
public class HomepageTranslation {
    @Id
    @Column(length = 2)
    private String language;

    @Column(name = "greeting", nullable = false, length = 200)
    private String greeting = "";

    @Column(name = "intro", nullable = false, length = 500)
    private String intro = "";

    @Column(nullable = false, columnDefinition = "TEXT")
    private String desc1;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String desc2;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String contactPublic;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String contactProf;

    @Column(name = "welcome_title", nullable = false, length = 200)
    private String welcomeTitle = "";

    @Column(name = "welcome_subtitle", nullable = false, length = 500)
    private String welcomeSubtitle = "";
}
