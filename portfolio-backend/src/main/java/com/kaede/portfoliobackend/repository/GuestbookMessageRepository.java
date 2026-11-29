package com.kaede.portfoliobackend.repository;

import com.kaede.portfoliobackend.entity.GuestbookMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public interface GuestbookMessageRepository extends JpaRepository<GuestbookMessage, Long> {
    @Query(value = """
            SELECT
                m.id AS "id",
                m.user_id AS "userId",
                m.content AS "content",
                m.created_at AS "createdAt",
                u.username AS "username",
                u.role AS "role",
                u.avatar_url AS "avatarUrl"
            FROM guestbook_messages m
            LEFT JOIN users u ON m.user_id = u.id
            ORDER BY m.created_at DESC, m.id DESC
            """, nativeQuery = true)
    List<Map<String, Object>> findAllWithAuthors();
}
