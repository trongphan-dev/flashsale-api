package com.trongphan.flashsale_api.service;

import com.trongphan.flashsale_api.ContainersConfig;
import com.trongphan.flashsale_api.dto.request.OrderRequest;
import com.trongphan.flashsale_api.dto.response.OrderResponse;
import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.orderStatus.OrderStatus;
import com.trongphan.flashsale_api.repository.OrderRepository;
import com.trongphan.flashsale_api.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves the rollback-only pitfall is handled: InventoryService.deduct (REQUIRED, same
 * transaction) throws InsufficientStockException through its proxy, which marks the shared
 * transaction rollback-only BEFORE the caller can catch it. Without noRollbackFor, committing
 * the FAILED order would blow up with UnexpectedRollbackException (HTTP 500).
 */
@SpringBootTest
@Import(ContainersConfig.class)
class OrderTransactionRollbackTest {

    @Autowired
    private OrderService orderService;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private OrderRepository orderRepository;

    @Test
    @Transactional
    void placeOrder_whenInsufficientStock_commitsFailedOrderWithoutUnexpectedRollback() {
        Product product = new Product();
        product.setName("Laptop");
        product.setPrice(BigDecimal.valueOf(100));
        product.setStock(1);
        product = productRepository.save(product);

        OrderRequest request = new OrderRequest();
        request.setUserId(1L);
        request.setProductId(product.getId());
        request.setQty(5);

        long ordersBefore = orderRepository.count();

        OrderResponse response = orderService.createOrder(request);

        assertThat(response.status()).isEqualTo(OrderStatus.FAILED);
        assertThat(orderRepository.count()).isEqualTo(ordersBefore + 1);

        Product reloaded = productRepository.findById(product.getId()).orElseThrow();
        assertThat(reloaded.getStock()).isEqualTo(1);
    }
}
