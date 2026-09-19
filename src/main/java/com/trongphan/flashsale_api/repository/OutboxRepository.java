package com.trongphan.flashsale_api.repository;

import com.trongphan.flashsale_api.entity.Outbox;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface OutboxRepository extends JpaRepository<Outbox, UUID> {

    @Transactional
    @Query(value = "Select * FROM outbox WHERE published_at IS NULL ORDER BY created_at ASC LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<Outbox> fetchAndLockEvent(@Param("limit") int limit);

    @Transactional
    @Modifying
    @Query("UPDATE Outbox o SET o.publishedAt = :now WHERE o.id IN :ids")
    void markAsPublished(@Param("ids") List<UUID> ids, @Param("now") Instant now);
}
