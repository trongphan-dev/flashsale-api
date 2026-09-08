package com.trongphan.flashsale_api.service;

import com.trongphan.flashsale_api.dto.request.ProductRequest;
import com.trongphan.flashsale_api.dto.response.ProductResponse;
import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.exception.InsufficientStockException;
import com.trongphan.flashsale_api.exception.ResourceNotFoundException;
import com.trongphan.flashsale_api.repository.ProductRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;

    public Product getProduct(Long id) {
        return productRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException(id));
    }

    @Cacheable(value = "products_details", key = "#id")
    public ProductResponse getProductDetails(Long id) {
        return productRepository.findWithCategoryById(id).map(ProductResponse::from).orElseThrow(() -> new ResourceNotFoundException(id));
    }

    @Transactional
    public Page<ProductResponse> getProducts(String name, BigDecimal minPrice, BigDecimal maxPrice, Pageable pageable) {
        Sort idSort = Sort.by(Sort.Direction.DESC, "id");
        Sort finalSort = pageable.getSort().isSorted() ? pageable.getSort().and(idSort) : idSort;

        Pageable stablePageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), finalSort);
        return productRepository.search(name, minPrice, maxPrice, stablePageable).map(ProductResponse::from);
    }

    @Transactional
    public Product create(Product product) {
        return productRepository.save(product);
    }

    @Transactional
    @CacheEvict(value = "products_details", key = "#id")
    public Product update(Long id, @Valid ProductRequest req) {
        Product findProduct = this.getProduct(id);
        findProduct.setName(req.getName());
        findProduct.setPrice(req.getPrice());
        findProduct.setStock(req.getStock());
        findProduct.setFlashSalePrice(req.getFlashSalePrice());
        findProduct.setFlashSaleStart(req.getFlashSaleStart());
        findProduct.setFlashSaleEnd(req.getFlashSaleEnd());
        return productRepository.save(findProduct);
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
        // try {
        //     Thread.sleep(1500);
        // } catch (InterruptedException e) {
        //     Thread.currentThread().interrupt();
        // }
        if (quantity > stock) {
            throw new InsufficientStockException(productId);
        }
        p.setStock(stock - quantity);
        productRepository.saveAndFlush(p);
    }

}
