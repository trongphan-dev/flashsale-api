package com.trongphan.flashsale_api.dto;

import com.trongphan.flashsale_api.entity.Product;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
public class ProductResponse {
    private Long id;

    private String name;

    private BigDecimal price;

    private Integer stock;

    private BigDecimal flashSalePrice;

    private LocalDateTime flashSaleStart;

    private LocalDateTime flashSaleEnd;

    private String categoryName;

    public static ProductResponse from(Product product) {
        ProductResponse res = new ProductResponse();
        res.setId(product.getId());
        res.setName(product.getName());
        res.setPrice(product.getPrice());
        res.setStock(product.getStock());
        res.setFlashSalePrice(product.getFlashSalePrice());
        res.setFlashSaleStart(product.getFlashSaleStart());
        res.setFlashSaleEnd(product.getFlashSaleEnd());
        res.setCategoryName(product.getCategory().getName());
        return res;
    }
}
