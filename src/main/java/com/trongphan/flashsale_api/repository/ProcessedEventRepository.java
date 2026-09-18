package com.trongphan.flashsale_api.repository;

import com.trongphan.flashsale_api.entity.ProcessedEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, UUID> {
    @Modifying
    @Query(value = "INSERT INTO processed_events(event_id) VALUES (:id) ON CONFLICT DO NOTHING", nativeQuery = true)
    int register(@Param("id") UUID id);
}
