package com.trongphan.flashsale_api.service;


import com.trongphan.flashsale_api.dto.OrderCreatedEvent;
import com.trongphan.flashsale_api.dto.request.OrderRequest;
import com.trongphan.flashsale_api.dto.response.OrderResponse;
import com.trongphan.flashsale_api.entity.Order;
import com.trongphan.flashsale_api.entity.Outbox;
import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.exception.InsufficientStockException;
import com.trongphan.flashsale_api.exception.ResourceNotFoundException;
import com.trongphan.flashsale_api.orderStatus.OrderStatus;
import com.trongphan.flashsale_api.repository.OrderRepository;
import com.trongphan.flashsale_api.repository.OutboxRepository;
import com.trongphan.flashsale_api.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final ProductRepository productRepository;

    private final OrderRepository orderRepository;

    private final InventoryService inventoryService;

    private final OutboxRepository outboxRepository;

    private final OutboxEventSerializer outboxEventSerializer;

    @Transactional
    public OrderResponse createOrder(OrderRequest orderRequest) {
        Long userId = orderRequest.getUserId();
        Long productId = orderRequest.getProductId();
        int qty = orderRequest.getQty();
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException(productId));

        Order order = new Order();
        order.setUserId(userId);
        order.setProduct(product);
        order.setQuantity(qty);
        order.setTotalPrice(product.getPrice().multiply(BigDecimal.valueOf(qty)));
        order.setStatus(OrderStatus.PENDING);
        order.setCreatedAt(LocalDateTime.now());
        orderRepository.save(order);

        try {
            inventoryService.deduct(productId, qty);
            order.setStatus(OrderStatus.CONFIRMED);
            Instant now = Instant.now();
            OrderCreatedEvent orderCreatedEvent = new OrderCreatedEvent(UUID.randomUUID(), order.getId(), product.getId(), order.getQuantity(), now);

            String orderCreatedTopic = "order-created";
            String jsonPayload = outboxEventSerializer.serialize(orderCreatedEvent);
            Outbox outbox = new Outbox();
            outbox.setId(UUID.randomUUID());
            outbox.setMsgKey(String.valueOf(order.getId()));
            outbox.setTopic(orderCreatedTopic);
            outbox.setPayload(jsonPayload);
            outbox.setCreatedAt(now);
            outboxRepository.save(outbox);
        } catch (InsufficientStockException e) {
            order.setStatus(OrderStatus.FAILED);
        }
        return OrderResponse.from(order);
    }
}
