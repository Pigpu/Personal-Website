package com.kaede.portfoliobackend.repository;

import com.kaede.portfoliobackend.entity.HomepageInterestTag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface HomepageInterestTagRepository extends JpaRepository<HomepageInterestTag, Long> {
    List<HomepageInterestTag> findAllByOrderBySortOrderAscIdAsc();

    @Query("SELECT COALESCE(MAX(t.sortOrder), -1) FROM HomepageInterestTag t")
    int findMaxSortOrder();
}
