package com.kaede.portfoliobackend.repository;

import com.kaede.portfoliobackend.entity.LifePhoto;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LifePhotoRepository extends JpaRepository<LifePhoto, Long> {
    List<LifePhoto> findAllByOrderByPinnedDescTakenDateDescCreatedAtDescIdDesc();
}
