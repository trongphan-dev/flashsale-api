package com.trongphan.flashsale_api.repository;

import com.trongphan.flashsale_api.ContainersConfig;
import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.facade.ProductStockFacade;
import com.trongphan.flashsale_api.service.ProductService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

@SpringBootTest
@Import(ContainersConfig.class)
class ProductOptimisticLockTest {

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private ProductStockFacade productStockFacade;

    @Autowired
    private ProductService productService;

    @Test
    @DisplayName("2 thread cùng update 1 record -> Đúng 1 thread thành công, 1 thread nhận OptimisticLockingException")
    @Transactional
    void testOptimisticLockingConflict() throws InterruptedException {
        // 1. Chuẩn bị dữ liệu ban đầu
        Product saveProduct = new Product();
        saveProduct.setName("Laptop");
        saveProduct.setPrice(BigDecimal.ONE);
        Product product = productRepository.save(saveProduct);
        Long productId = product.getId();

        // Cấu hình Concurrency
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneGate = new CountDownLatch(2);

        // Lưu kết quả của 2 thread (success hoặc exception)
        AtomicReference<Throwable> thread1Exception = new AtomicReference<>();
        AtomicReference<Throwable> thread2Exception = new AtomicReference<>();

        // 2. Định nghĩa công việc của 2 thread
        Consumer<AtomicReference<Throwable>> updateTask = (exceptionHolder) -> {
            try {
                startGate.await();

                transactionTemplate.executeWithoutResult(status -> {
                    Product p = productRepository.findById(productId).orElseThrow();

                    p.setPrice(p.getPrice().add(BigDecimal.valueOf(50)));

                    productRepository.saveAndFlush(p);
                });
            } catch (Throwable e) {
                exceptionHolder.set(e);   // Lưu exception của thread
            } finally {
                doneGate.countDown();
            }
        };

        // 3. Khởi chạy 2 thread
        executor.submit(() -> updateTask.accept(thread1Exception));
        executor.submit(() -> updateTask.accept(thread2Exception));

        // Mở cổng xuất phát!
        startGate.countDown();

        // Chờ cả 2 thread hoàn thành (tối đa 5s tránh deadlock/hanging)
        boolean finished = doneGate.await(5, TimeUnit.SECONDS);
        executor.shutdown();

        assertThat(finished).isTrue();

        // 4. Kiểm tra Assertion (Assert)
        Throwable ex1 = thread1Exception.get();
        Throwable ex2 = thread2Exception.get();

        // Điều kiện: Một trong hai thread phải bị lọt Exception
        boolean thread1Failed = ex1 instanceof ObjectOptimisticLockingFailureException
                || (ex1 != null && ex1.getCause() instanceof ObjectOptimisticLockingFailureException);

        boolean thread2Failed = ex2 instanceof ObjectOptimisticLockingFailureException
                || (ex2 != null && ex2.getCause() instanceof ObjectOptimisticLockingFailureException);

        // Đảm bảo: Đúng 1 thread thành công (exception = null) và 1 thread thất bại
        assertThat(thread1Failed ^ thread2Failed)
                .withFailMessage("Phải có ĐÚNG 1 thread thất bại do Optimistic Lock! (Thread1 ex: %s, Thread2 ex: %s)", ex1, ex2)
                .isTrue();

        // Verify lại dưới DB: Version phải tăng lên 1 (chỉ 1 update thành công)
        Product updatedProduct = productRepository.findById(productId).orElseThrow();
        assertThat(updatedProduct.getVersion()).isEqualTo(product.getVersion() + 1);
    }

    @Test
    public void testDecreaseStockWithRetry() throws InterruptedException {
        Product saveProduct = new Product();
        saveProduct.setName("Retry Stock Product");
        saveProduct.setPrice(BigDecimal.valueOf(100));
        saveProduct.setStock(90);
        Long productId = productRepository.save(saveProduct).getId();

        ExecutorService executorService = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);

        Runnable task = () -> {
            try {
                start.await();
                productStockFacade.decreaseStockWithRetry(productId, 5);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            } finally {
                done.countDown();
            }
        };

        executorService.submit(task);
        executorService.submit(task);
        start.countDown();
        executorService.shutdown();

        boolean finished = executorService.awaitTermination(10, TimeUnit.SECONDS);

        Product updatedProduct = productRepository.findById(productId).orElseThrow();
        assertThat(updatedProduct.getStock()).isEqualTo(80);
    }

    @Test
    public void testPessimisticLock() throws ExecutionException, InterruptedException {
        Product saveProduct = new Product();
        saveProduct.setName("Pessimistic Lock Product");
        saveProduct.setPrice(BigDecimal.valueOf(100));
        saveProduct.setStock(100);
        Long productId = productRepository.save(saveProduct).getId();

        ExecutorService executorService = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);

        Callable<Void> task1 = () -> {
            start.await();
            productService.decreaseStockWithPessimisticLock(productId, 10, "Thread-1");
            return null;
        };

        Callable<Void> task2 = () -> {
            start.await();
            productService.decreaseStockWithPessimisticLock(productId, 10, "Thread-2");
            return null;
        };

        Future<Void> f1 = executorService.submit(task1);
        Future<Void> f2 = executorService.submit(task2);

        start.countDown(); // Xuất phát!

        f1.get();
        f2.get();
        executorService.shutdown();

        Product updatedProduct = productRepository.findById(productId).orElseThrow();
        assertThat(updatedProduct.getStock()).isEqualTo(80);
    }
}