package com.trongphan.flashsale_api.repository;

import com.trongphan.flashsale_api.ContainersConfig;
import com.trongphan.flashsale_api.entity.FlashSale;
import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.orderStatus.FlashSaleStatus;
import com.trongphan.flashsale_api.service.FlashSaleService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

@SpringBootTest
@Import(ContainersConfig.class)
public class FlashSaleRaceConditionTest {
    @Autowired
    private FlashSaleService flashSaleService;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private FlashSaleRepository flashSaleRepository;
    @Autowired
    private ProductRepository productRepository;

    @Test
    @Transactional
    public void testFlashSale_raceCondition() throws InterruptedException {
        int totalUsers = 100;

        Product saveProduct = new Product();
        saveProduct.setName("Laptop");
        saveProduct.setPrice(BigDecimal.valueOf(100L));
        saveProduct.setStock(100);
        Product product = productRepository.save(saveProduct);
        Long productId = product.getId();

        FlashSale flashSale = FlashSale.builder()
                .product(saveProduct)
                .salePrice(BigDecimal.valueOf(50L))
                .availableStock(10)
                .startAt(LocalDateTime.now().minusHours(1))
                .endAt(LocalDateTime.now().plusDays(7))
                .status(FlashSaleStatus.ACTIVE)
                .build();
        flashSaleRepository.save(flashSale);

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executorService = Executors.newFixedThreadPool(totalUsers);

        AtomicInteger successCounter = new AtomicInteger(0);
        AtomicInteger failCounter = new AtomicInteger(0);
        CountDownLatch doneGate = new CountDownLatch(totalUsers);

        Runnable task = () -> {
            try {
                start.await();
                flashSaleService.buyWithoutLock(flashSale.getId(), 1L);
                successCounter.incrementAndGet();
            } catch (InterruptedException e) {
                failCounter.incrementAndGet();
                throw new RuntimeException(e);
            } finally {
                doneGate.countDown();
            }
        };

        for (int i = 0; i < totalUsers; i++) {
            executorService.submit(task);
        }

        start.countDown();
        executorService.shutdown();
        boolean finished = doneGate.await(15, TimeUnit.SECONDS);
        assertThat(finished).isTrue();

        long actualOrderCount = orderRepository.count();
        FlashSale updatedFlashSale = flashSaleRepository.findById(flashSale.getId()).orElseThrow();

        System.out.println("==================================================");
        System.out.printf("👉 Orders created: %d (expected max: 10)%n", actualOrderCount);
        System.out.printf("👉 Stock remaining in DB: %d%n", updatedFlashSale.getAvailableStock());
        System.out.printf("👉 Threads reporting success: %d | fail: %d%n", successCounter.get(), failCounter.get());
        System.out.println("==================================================");

        assertThat(actualOrderCount)
                .withFailMessage("Expected the no-lock path to oversell, but order count (%d) stayed within stock (10)", actualOrderCount)
                .isGreaterThan(10L);
    }

    @Test
    @Transactional
    public void testFlashSale_PessimisticLock() throws InterruptedException {
        int totalUsers = 100;

        Product saveProduct = new Product();
        saveProduct.setName("Laptop");
        saveProduct.setPrice(BigDecimal.valueOf(100L));
        saveProduct.setStock(100);
        Product product = productRepository.save(saveProduct);

        FlashSale flashSale = FlashSale.builder()
                .product(saveProduct)
                .salePrice(BigDecimal.valueOf(50L))
                .availableStock(10)
                .startAt(LocalDateTime.now().minusHours(1))
                .endAt(LocalDateTime.now().plusDays(7))
                .status(FlashSaleStatus.ACTIVE)
                .build();
        flashSaleRepository.save(flashSale);

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executorService = Executors.newFixedThreadPool(totalUsers);

        AtomicInteger successCounter = new AtomicInteger(0);
        AtomicInteger failCounter = new AtomicInteger(0);
        CountDownLatch doneGate = new CountDownLatch(totalUsers);

        Runnable task = () -> {
            try {
                start.await();
                flashSaleService.buyPessimistic(flashSale.getId(), 1L);
                successCounter.incrementAndGet();
            } catch (InterruptedException e) {
                failCounter.incrementAndGet();
                throw new RuntimeException(e);
            } finally {
                doneGate.countDown();
            }
        };

        for (int i = 0; i < totalUsers; i++) {
            executorService.submit(task);
        }

        start.countDown();
        executorService.shutdown();
        boolean finished = doneGate.await(15, TimeUnit.SECONDS);
        assertThat(finished).isTrue();

        long actualOrderCount = orderRepository.count();
        FlashSale updatedFlashSale = flashSaleRepository.findById(flashSale.getId()).orElseThrow();

        System.out.println("==================================================");
        System.out.printf("👉 Orders created: %d (expected max: 10)%n", actualOrderCount);
        System.out.printf("👉 Stock remaining in DB: %d%n", updatedFlashSale.getAvailableStock());
        System.out.printf("👉 Threads reporting success: %d | fail: %d%n", successCounter.get(), failCounter.get());
        System.out.println("==================================================");

        assertThat(successCounter.get()).isEqualTo(10);
        assertThat(updatedFlashSale.getAvailableStock()).isEqualTo(0);
    }
}
