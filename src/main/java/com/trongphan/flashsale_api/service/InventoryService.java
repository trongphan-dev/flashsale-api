package com.trongphan.flashsale_api.service;

import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.exception.InsufficientStockException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryService {

    private final ProductService productService;

    @Transactional(propagation = Propagation.REQUIRED, noRollbackFor = InsufficientStockException.class)
    public void deduct(Long productId, int quantity) {
        Product p = productService.getProduct(productId);
        int stock = p.getStock();
        if (stock < quantity) {
            throw new InsufficientStockException(productId);
        }
        p.setStock(stock - quantity);
    }
}
