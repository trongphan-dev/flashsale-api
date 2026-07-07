package com.trongphan.flashsale_api.entity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
public class Product {
    @NotNull
    private String id;

    @NotBlank
    private String name;

    @Positive
    private BigDecimal price;

    @Positive
    private Double stock;

    @Positive
    private BigDecimal flashSalePrice;

    private LocalDateTime flashSaleStart;

    private LocalDateTime flashSaleEnd;
}
