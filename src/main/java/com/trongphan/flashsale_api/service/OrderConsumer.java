package com.trongphan.flashsale_api.service;

import com.trongphan.flashsale_api.dto.OrderCreatedEvent;
import com.trongphan.flashsale_api.repository.ProcessedEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderConsumer {
    private final ProcessedEventRepository processedEventRepository;

    private final InventoryService inventoryService;

    @KafkaListener(topics = "order-created", groupId = "inventory-service")
    @Transactional
    public void onOrderCreated(OrderCreatedEvent orderCreatedEvent) {
        processedEventRepository.register(orderCreatedEvent.eventId());
    }
}
