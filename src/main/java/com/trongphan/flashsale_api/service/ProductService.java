package com.trongphan.flashsale_api.service;

import com.trongphan.flashsale_api.dto.ProductRequest;
import com.trongphan.flashsale_api.dto.ProductResponse;
import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.exception.ProductNotFoundException;
import com.trongphan.flashsale_api.repository.ProductRepository;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;

    public Optional<Product> getProduct(Long id) {
        Optional<Product> product = productRepository.findById(id);
        if (product.isEmpty()) {
            throw new ProductNotFoundException(id);
        }
        return Optional.ofNullable(product.get());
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

    public Optional<Product> update(Long id, @Valid ProductRequest req) {
        Product findProduct = this.getProduct(id).get();
        findProduct.setName(req.getName());
        findProduct.setPrice(req.getPrice());
        findProduct.setStock(req.getStock());
        findProduct.setFlashSalePrice(req.getFlashSalePrice());
        findProduct.setFlashSaleStart(req.getFlashSaleStart());
        findProduct.setFlashSaleEnd(req.getFlashSaleEnd());
        return Optional.of(this.create(findProduct));
    }

    public void delete(Long id) {
        Product findProduct = this.getProduct(id).get();
        productRepository.delete(findProduct);
    }
}
