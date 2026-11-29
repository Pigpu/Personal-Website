package com.kaede.portfoliobackend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "guestbook_counter")
public class GuestbookCounter {
    @Id
    private Long id = 1L;

    @Column(name = "check_in_count", nullable = false)
    private Long checkInCount = 0L;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
