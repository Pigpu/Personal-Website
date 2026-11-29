package com.kaede.portfoliobackend.repository;

import com.kaede.portfoliobackend.entity.GuestbookCounter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface GuestbookCounterRepository extends JpaRepository<GuestbookCounter, Long> {
    @Query(value = """
            INSERT INTO guestbook_counter (id, check_in_count, updated_at)
            VALUES (1, 1, CURRENT_TIMESTAMP)
            ON CONFLICT (id) DO UPDATE
            SET check_in_count = guestbook_counter.check_in_count + 1,
                updated_at = CURRENT_TIMESTAMP
            RETURNING check_in_count
            """, nativeQuery = true)
    Long incrementAndGetCheckInCount();
}
