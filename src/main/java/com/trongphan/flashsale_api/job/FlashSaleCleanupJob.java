package com.trongphan.flashsale_api.job;

import com.trongphan.flashsale_api.repository.FlashSaleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class FlashSaleCleanupJob {

    private final FlashSaleRepository flashSaleRepository;

    @Scheduled(fixedDelay = 300_000)
    @Transactional
    public void cleanupExpiredFlashSales() {
        LocalDateTime now = LocalDateTime.now();

        int updatedFlashSale = flashSaleRepository.expireExpiredFlashSale(now);

        if (updatedFlashSale > 0) {
            log.info("[Job Cleanup] Đã chuyển sang ENDED cho {} đợt FlashSale hết hạn.", updatedFlashSale);
        } else {
            log.info("[Job Cleanup] Không có đợt FlashSale nào hết hạn.");
        }
    }
}
