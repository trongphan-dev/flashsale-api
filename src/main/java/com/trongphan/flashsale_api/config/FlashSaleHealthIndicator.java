package com.trongphan.flashsale_api.config;

import com.trongphan.flashsale_api.orderStatus.FlashSaleStatus;
import com.trongphan.flashsale_api.repository.FlashSaleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FlashSaleHealthIndicator implements HealthIndicator {

    private final FlashSaleRepository flashSaleRepository;

    @Override
    public Health health() {
        try {
            long activeSales = flashSaleRepository.countByStatus(FlashSaleStatus.ACTIVE);
            return Health.up().withDetail("activeSales", activeSales).build();
        } catch (Exception e) {
            return Health.down(e).build();
        }
    }
}
