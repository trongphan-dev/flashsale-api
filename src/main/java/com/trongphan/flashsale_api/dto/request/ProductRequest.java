package com.trongphan.flashsale_api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Builder
@AllArgsConstructor
public class ProductRequest {
    @NotBlank
    private String name;

    @Positive
    private BigDecimal price;

    @Positive
    private Integer stock;

    @Positive
    private BigDecimal flashSalePrice;

    private LocalDateTime flashSaleStart;

    private LocalDateTime flashSaleEnd;
}
