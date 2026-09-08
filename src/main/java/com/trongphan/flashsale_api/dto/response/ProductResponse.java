package com.trongphan.flashsale_api.dto.response;

import com.trongphan.flashsale_api.entity.Product;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProductResponse implements Serializable {
    private Long id;

    private String name;

    private BigDecimal price;

    private Integer stock;

    private BigDecimal flashSalePrice;

    private LocalDateTime flashSaleStart;

    private LocalDateTime flashSaleEnd;

    private String categoryName;

    public static ProductResponse from(Product product) {
        return ProductResponse.builder()
                .id(product.getId())
                .name(product.getName())
                .price(product.getPrice())
                .stock(product.getStock())
                .flashSalePrice(product.getFlashSalePrice())
                .flashSaleStart(product.getFlashSaleStart())
                .flashSaleEnd(product.getFlashSaleEnd())
                .categoryName(product.getCategory() != null ? product.getCategory().getName() : null)
                .build();
    }
}
