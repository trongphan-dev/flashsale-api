package com.trongphan.flashsale_api.service;

import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.exception.ProductNotFoundException;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class ProductService {

    private Map<String, Product> productMap = new HashMap<>();

    public Optional<Product> getProduct(String id) {
        if (!productMap.containsKey(id)) {
            throw new ProductNotFoundException(id);
        }
        return Optional.ofNullable(productMap.get(id));
    }

    public List<Product> getProducts() {
        List<Product> products = new ArrayList<>(productMap.values());
        return products;
    }

    public Product create(Product product) {
        productMap.put(product.getId(), product);
        return product;
    }

    public Optional<Product> update(String id, Product product) {
        if (!productMap.containsKey(id)) {
            return Optional.empty();
        }
        productMap.put(product.getId(), product);
        return Optional.of(product);
    }

    public void delete(String id) {
        productMap.remove(id);
    }
}
