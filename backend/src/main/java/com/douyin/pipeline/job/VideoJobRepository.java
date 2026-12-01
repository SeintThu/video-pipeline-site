package com.douyin.pipeline.job;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VideoJobRepository extends JpaRepository<VideoJob, Long> {
    Optional<VideoJob> findBySourceUrl(String sourceUrl);
}
