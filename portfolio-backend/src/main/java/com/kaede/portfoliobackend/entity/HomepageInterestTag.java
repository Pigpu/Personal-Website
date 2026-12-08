package com.kaede.portfoliobackend.entity;

import jakarta.persistence.*;
import lombok.Data;

@Data
@Entity
@Table(name = "homepage_interest_tags")
public class HomepageInterestTag {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 0;

    @Column(name = "label_zh", nullable = false, length = 60)
    private String labelZh = "";

    @Column(name = "label_en", nullable = false, length = 60)
    private String labelEn = "";

    @Column(name = "label_ja", nullable = false, length = 60)
    private String labelJa = "";

    @Column(name = "description_zh", nullable = false, columnDefinition = "TEXT")
    private String descriptionZh = "";

    @Column(name = "description_en", nullable = false, columnDefinition = "TEXT")
    private String descriptionEn = "";

    @Column(name = "description_ja", nullable = false, columnDefinition = "TEXT")
    private String descriptionJa = "";
}
