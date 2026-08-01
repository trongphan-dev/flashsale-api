package com.trongphan.flashsale_api.dto.response;

import com.trongphan.flashsale_api.entity.Order;
import com.trongphan.flashsale_api.orderStatus.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderResponse(
        Long id,
        Long userId,
        Long productId,
        String productName,
        int quantity,
        BigDecimal totalPrice,
        OrderStatus status,
        LocalDateTime createdAt
) {
    public static OrderResponse from(Order o) {
        return new OrderResponse(
                o.getId(), o.getUserId(),
                o.getProduct().getId(), o.getProduct().getName(),
                o.getQuantity(), o.getTotalPrice(), o.getStatus(), o.getCreatedAt());
    }
}
