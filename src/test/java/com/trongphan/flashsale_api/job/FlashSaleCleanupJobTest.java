package com.trongphan.flashsale_api.job;

import com.trongphan.flashsale_api.ContainersConfig;
import com.trongphan.flashsale_api.entity.FlashSale;
import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.orderStatus.FlashSaleStatus;
import com.trongphan.flashsale_api.repository.FlashSaleRepository;
import com.trongphan.flashsale_api.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

@SpringBootTest
@Import(ContainersConfig.class)
public class FlashSaleCleanupJobTest {

    @Autowired
    private FlashSaleRepository flashSaleRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private FlashSaleCleanupJob flashSaleCleanupJob;

    @Test
    @Transactional
    public void testFlashSaleCleanupJob_success() {
        Product product = new Product();
        product.setName("Laptop");
        product.setPrice(BigDecimal.valueOf(100L));
        product.setStock(100);
        productRepository.save(product);

        FlashSale expiredSale = flashSaleRepository.save(FlashSale.builder()
                .product(product)
                .salePrice(new BigDecimal("500"))
                .availableStock(10)
                .startAt(LocalDateTime.now().minusHours(2))
                .endAt(LocalDateTime.now().minusMinutes(10))
                .status(FlashSaleStatus.ACTIVE)
                .build());

        FlashSale activeSale = flashSaleRepository.save(FlashSale.builder()
                .product(product)
                .salePrice(new BigDecimal("700"))
                .availableStock(10)
                .startAt(LocalDateTime.now().minusMinutes(10))
                .endAt(LocalDateTime.now().plusHours(1))
                .status(FlashSaleStatus.ACTIVE)
                .build());

        flashSaleCleanupJob.cleanupExpiredFlashSales();

        FlashSale updatedExpired = flashSaleRepository.findById(expiredSale.getId()).orElseThrow();
        FlashSale updatedActive = flashSaleRepository.findById(activeSale.getId()).orElseThrow();

        assertThat(updatedExpired.getStatus()).isEqualTo(FlashSaleStatus.ENDED);
        assertThat(updatedActive.getStatus()).isEqualTo(FlashSaleStatus.ACTIVE);
    }
}
