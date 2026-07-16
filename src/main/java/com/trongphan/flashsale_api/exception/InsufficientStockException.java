package com.trongphan.flashsale_api.exception;

public class InsufficientStockException extends RuntimeException {
    public InsufficientStockException(Long id) {
        super("This product is out of stock: " + id);
    }
}
