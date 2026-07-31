package com.trongphan.flashsale_api.repository;

import com.trongphan.flashsale_api.entity.Product;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

@DataJpaTest
public class ProductRepositoryTest {

    @MockitoBean
    ProductRepository repository;

    @Test
    public void getProduct_twoThread() throws InterruptedException {
        ExecutorService executorService = Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        List<Future<?>> futures = new ArrayList<>();

        Runnable task = () -> {
            Product p = repository.findById(1L).orElseThrow();

            ready.countDown();

            try {
                start.await();
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }

            p.setName(Thread.currentThread().getName());
            repository.saveAndFlush(p);
        };

        futures.add(executorService.submit(task));
        futures.add(executorService.submit(task));

        ready.await();
        start.countDown();
        executorService.shutdown();
    }

    @Test
    void test1() {
        Product p = new Product();
        p.setId(101L);
        p.setName("Test");
        repository.save(p);
    }
}
