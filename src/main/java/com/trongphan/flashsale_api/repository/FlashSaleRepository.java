package com.trongphan.flashsale_api.repository;

import com.trongphan.flashsale_api.entity.FlashSale;
import com.trongphan.flashsale_api.orderStatus.FlashSaleStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

@Repository
public interface FlashSaleRepository extends JpaRepository<FlashSale, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM FlashSale f WHERE f.id = :id")
    FlashSale findByIdForUpdate(@Param("id") Long id);

    @Modifying
    @Query("UPDATE FlashSale f SET f.availableStock = f.availableStock - 1 " +
            "WHERE f.id = :id AND f.availableStock >= :quantity")
    int decreaseStockAtomic(@Param("id") Long id, @Param("quantity") int quantity);

    @Modifying
    @Query("UPDATE FlashSale f SET f.status = 'ENDED' " +
            "WHERE f.status = 'ACTIVE' AND f.endAt < :now")
    int expireExpiredFlashSale(@Param("now") LocalDateTime now);

    long countByStatus(FlashSaleStatus status);
}
