package com.trongphan.flashsale_api.facade;

import com.trongphan.flashsale_api.service.ProductService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ProductStockFacade {

    private static final Logger log = LoggerFactory.getLogger(ProductStockFacade.class);

    private static final int MAX_RETRIES = 3;

    private static final long BACKOFF_PERIOD_MS = 50;

    private final ProductService productService;

    @CacheEvict(value = "products_details", key = "#id")
    public void decreaseStockWithRetry(Long productId, int quantity) {
        int count = 0;
        while (true) {
            try {
                count++;
                productService.decreaseStock(productId, quantity);
                return;
            } catch (ObjectOptimisticLockingFailureException e) {
                if (count > MAX_RETRIES) {
                    throw new IllegalStateException("FAIL WHEN DECREASE PRODUCT STOCK");
                }
                this.sleepUninterruptibly(BACKOFF_PERIOD_MS);
            }
        }
    }

    private void sleepUninterruptibly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
