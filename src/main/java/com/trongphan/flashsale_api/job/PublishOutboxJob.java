package com.trongphan.flashsale_api.job;

import com.trongphan.flashsale_api.entity.Outbox;
import com.trongphan.flashsale_api.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class PublishOutboxJob {

    private final OutboxRepository outboxRepository;

    private final KafkaTemplate<String, String> kafkaTemplate;

    @Scheduled(fixedDelay = 1000)
    @Transactional
    public void publishOutbox() {
        List<Outbox> outboxList = outboxRepository.fetchAndLockEvent(1000);
        if (outboxList.isEmpty()) return;
        List<UUID> uuidList = new ArrayList<>();

        outboxList.forEach(event -> {
            try {
                kafkaTemplate.send("order-created", event.getMsgKey(), event.getPayload()).get(5, TimeUnit.SECONDS);
                uuidList.add(event.getId());
            } catch (Exception e) {
                log.error("Failed to send outbox event id: {}", event.getId(), e);
            }
        });
        if (!CollectionUtils.isEmpty(uuidList)) {
            outboxRepository.markAsPublished(uuidList, Instant.now());
        }
    }
}
