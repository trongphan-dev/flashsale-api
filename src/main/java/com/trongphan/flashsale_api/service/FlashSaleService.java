package com.trongphan.flashsale_api.service;

import com.trongphan.flashsale_api.entity.FlashSale;
import com.trongphan.flashsale_api.entity.Order;
import com.trongphan.flashsale_api.exception.ResourceNotFoundException;
import com.trongphan.flashsale_api.orderStatus.FlashSaleStatus;
import com.trongphan.flashsale_api.orderStatus.OrderStatus;
import com.trongphan.flashsale_api.repository.FlashSaleRepository;
import com.trongphan.flashsale_api.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class FlashSaleService {

    private final FlashSaleRepository flashSaleRepository;

    private final OrderRepository orderRepository;

    private final ProductService productService;

    // Bản KHÔNG lock — giữ lại làm demo race condition cho FlashSaleRaceConditionTest.
    // Không được gọi từ controller: check-then-set không nguyên tử, oversell dưới tải đồng thời.
    @Transactional
    public Long buyWithoutLock(Long flashSaleId, Long userId) {
        FlashSale flashSale = flashSaleRepository.findById(flashSaleId).orElseThrow(() -> new ResourceNotFoundException(flashSaleId));

        Long productId = flashSale.getProduct().getId();

        LocalDateTime now = LocalDateTime.now();

        productService.getProduct(productId);
        if (flashSale.getStatus() != FlashSaleStatus.ACTIVE || now.isBefore(flashSale.getStartAt()) || now.isAfter(flashSale.getEndAt())) {
            throw new IllegalStateException("Chương trình Flash Sale hiện không hoạt động!");
        }

        int stock = flashSale.getAvailableStock();
        if (stock <= 0) {
            throw new IllegalStateException("Sold out");
        }

        flashSale.setAvailableStock(stock - 1);
        flashSaleRepository.saveAndFlush(flashSale);

        Order order = Order.builder()
                .userId(userId)
                .product(flashSale.getProduct())
                .flashSale(flashSale)
                .totalPrice(flashSale.getSalePrice())
                .status(OrderStatus.CONFIRMED)
                .build();

        orderRepository.save(order);
        return flashSale.getId();
    }

    @Transactional
    public Long buyPessimistic(Long flashSaleId, Long userId) {
        FlashSale flashSale = flashSaleRepository.findByIdForUpdate(flashSaleId);
        if (flashSale == null) {
            throw new ResourceNotFoundException(flashSaleId);
        }

        Long productId = flashSale.getProduct().getId();

        LocalDateTime now = LocalDateTime.now();

        productService.getProduct(productId);
        if (flashSale.getStatus() != FlashSaleStatus.ACTIVE || now.isBefore(flashSale.getStartAt()) || now.isAfter(flashSale.getEndAt())) {
            throw new IllegalStateException("Chương trình Flash Sale hiện không hoạt động!");
        }

        int stock = flashSale.getAvailableStock();
        if (stock <= 0) {
            throw new IllegalStateException("Sold out");
        }

        flashSale.setAvailableStock(stock - 1);
        flashSaleRepository.save(flashSale);

        Order order = Order.builder()
                .userId(userId)
                .product(flashSale.getProduct())
                .flashSale(flashSale)
                .totalPrice(flashSale.getSalePrice())
                .status(OrderStatus.CONFIRMED)
                .build();

        orderRepository.save(order);
        return flashSale.getId();
    }

}
