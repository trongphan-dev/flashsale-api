package com.trongphan.flashsale_api.dto;

import java.time.Instant;
import java.util.UUID;

public record OrderCreatedEvent(UUID eventId, Long orderId, Long productId, int quantity, Instant occurredAt) {
}
