package com.trongphan.flashsale_api.benmark;

import com.trongphan.flashsale_api.ContainersConfig;
import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.facade.ProductStockFacade;
import com.trongphan.flashsale_api.repository.ProductRepository;
import com.trongphan.flashsale_api.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=50")
@Import(ContainersConfig.class)
class LockBenchmarkTest {

    @Autowired
    ProductStockFacade facade;

    @Autowired
    ProductService productService;

    @Autowired
    ProductRepository productRepository;

    record Result(List<Double> latMs, int success, int fail, long wallMs) {
    }

    @Test
    void benchmark() throws Exception {
        Consumer<Long> optimistic = id -> facade.decreaseStockWithRetry(id, 1);
        Consumer<Long> pessimistic = id -> {
            try {
                productService.decreaseStockWithPessimisticLock(id, 1, Thread.currentThread().getName());
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        };

        run(10, pessimistic);  // warmup - bo ket qua
        run(10, optimistic);   // warmup - bo ket qua

        report("PESSIMISTIC x10", run(10, pessimistic));
        report("OPTIMISTIC  x10", run(10, optimistic));
        report("PESSIMISTIC x50", run(50, pessimistic));
        report("OPTIMISTIC  x50", run(50, optimistic));

        // oversell check: 50 nguoi mua, kho chi co 49 -> dung 49 thanh cong, 1 het hang, kho ve 0
        report("PESSIMISTIC 50/49", run(50, 49, pessimistic));
    }

    private Long seedProduct(int stock) {
        Product p = new Product();               // entity MOI - bai hoc StaleObjectState
        p.setName("bench-" + System.nanoTime());
        p.setPrice(BigDecimal.ONE);
        p.setStock(stock);
        return productRepository.save(p).getId();
    }

    private Result run(int nThreads, Consumer<Long> call) throws Exception {
        return run(nThreads, nThreads, call);
    }

    private Result run(int nThreads, int stock, Consumer<Long> call) throws Exception {
        Long id = seedProduct(stock);
        List<Double> lat = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger ko = new AtomicInteger();
        CountDownLatch gate = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(nThreads);
        ExecutorService pool = Executors.newFixedThreadPool(nThreads);

        for (int i = 0; i < nThreads; i++) {
            pool.submit(() -> {
                try {
                    gate.await();                          // moi thread xuat phat CUNG LUC
                    long t0 = System.nanoTime();
                    call.accept(id);
                    lat.add((System.nanoTime() - t0) / 1_000_000.0);
                    ok.incrementAndGet();
                } catch (Exception e) {
                    System.out.println("FAIL: " + e.getClass().getName() + " | " + e.getMessage());
                    ko.incrementAndGet();                  // optimistic het 3 retry se roi vao day
                } finally {
                    done.countDown();
                }
            });
        }
        long w0 = System.nanoTime();
        gate.countDown();
        done.await();
        pool.shutdown();
        System.out.println("final stock = " + productRepository.findById(id).orElseThrow().getStock());
        return new Result(lat, ok.get(), ko.get(), (System.nanoTime() - w0) / 1_000_000);
    }

    private Double pct(List<Double> xs, double p) {
        List<Double> s = xs.stream().sorted().toList();
        return s.isEmpty() ? -1 : s.get(Math.max(0, (int) Math.ceil(p * s.size()) - 1));
    }

    private void report(String name, Result r) {
        System.out.printf("%-18s success=%-3d fail=%-3d wall=%-6dms p50=%-7.1f p95=%-7.1f p99=%.1f%n",
                name, r.success(), r.fail(), r.wallMs(),
                pct(r.latMs(), 0.50), pct(r.latMs(), 0.95), pct(r.latMs(), 0.99));
    }
}
