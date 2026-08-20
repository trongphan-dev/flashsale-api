package com.trongphan.flashsale_api.facade;

import com.trongphan.flashsale_api.service.ProductService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ProductStockFacade {

    private static final Logger log = LoggerFactory.getLogger(ProductStockFacade.class);

    private static final int MAX_RETRIES = 3;

    private static final long BACKOFF_PERIOD_MS = 50;

    private final ProductService productService;

    public void decreaseStockWithRetry(Long productId, int quantity) {
        int count = 0;
        while (true) {
            try {
                count++;
//                log.info("Lần thử thứ {}/{} - Giảm stock sản phẩm ID: {}", count, MAX_RETRIES, productId);
                productService.decreaseStock(productId, quantity);
//                log.info("Thành công giảm stock ở lần thử thứ {}", count);
                return;
            } catch (ObjectOptimisticLockingFailureException e) {
                log.warn("Xung đột Version (Optimistic Lock) tại lần thử thứ {}", count);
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
