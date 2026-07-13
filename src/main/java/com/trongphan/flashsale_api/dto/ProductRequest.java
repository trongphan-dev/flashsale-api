package com.trongphan.flashsale_api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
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
