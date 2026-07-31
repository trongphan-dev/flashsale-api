package com.trongphan.flashsale_api.service;

import com.trongphan.flashsale_api.dto.ProductRequest;
import com.trongphan.flashsale_api.dto.ProductResponse;
import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.exception.InsufficientStockException;
import com.trongphan.flashsale_api.exception.ProductNotFoundException;
import com.trongphan.flashsale_api.repository.ProductRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;

    public Product getProduct(Long id) {
        Optional<Product> product = productRepository.findById(id);
        if (product.isEmpty()) {
            throw new ProductNotFoundException(id);
        }
        return product.get();
    }

    @Transactional
    public Page<ProductResponse> getProducts(String name, BigDecimal minPrice, BigDecimal maxPrice, Pageable pageable) {
        return productRepository.search(name, minPrice, maxPrice, pageable).map(ProductResponse::from);
    }

    public List<ProductResponse> getListProduct() {
        return productRepository.findAllWithCategoryGraph().stream().map(ProductResponse::from).toList();
    }

    @Transactional
    public Product create(Product product) {
        return productRepository.save(product);
    }

    public Product update(Long id, @Valid ProductRequest req) {
        Product findProduct = this.getProduct(id);
        findProduct.setName(req.getName());
        findProduct.setPrice(req.getPrice());
        findProduct.setStock(req.getStock());
        findProduct.setFlashSalePrice(req.getFlashSalePrice());
        findProduct.setFlashSaleStart(req.getFlashSaleStart());
        findProduct.setFlashSaleEnd(req.getFlashSaleEnd());
        return this.create(findProduct);
    }

    public void delete(Long id) {
        Product findProduct = this.getProduct(id);
        productRepository.delete(findProduct);
    }

    @Transactional(propagation = Propagation.REQUIRED, rollbackFor = Exception.class)
    public void decreaseStock(Long productId, int quantity) {
        Product p = this.getProduct(productId);
        int stock = p.getStock();
        if (quantity > stock) {
            throw new InsufficientStockException(productId);
        }
        p.setStock(stock - quantity);
        productRepository.saveAndFlush(p);
    }

    @Transactional(propagation = Propagation.REQUIRED, rollbackFor = Exception.class)
    public void decreaseStockWithPessimisticLock(Long productId, int quantity, String threadName) throws InterruptedException {
        System.out.printf("[%s] [%s] - Bắt đầu query FOR UPDATE...\n", Instant.now(), threadName);
        Product p = productRepository.findByIdForUpdate(productId);
        System.out.printf("[%s] [%s] - Đã lấy được Lock DB cho product id: %d\n", Instant.now(), threadName, productId);
        int stock = p.getStock();
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (quantity > stock) {
            throw new InsufficientStockException(productId);
        }
        p.setStock(stock - quantity);
        productRepository.saveAndFlush(p);
    }

}
