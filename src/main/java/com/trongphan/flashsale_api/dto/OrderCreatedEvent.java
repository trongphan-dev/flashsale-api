package com.trongphan.flashsale_api.dto;

import java.time.Instant;

public record OrderCreatedEvent(Long orderId, Long productId, int quantity, Instant occurredAt) {
}
