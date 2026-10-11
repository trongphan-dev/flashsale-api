package com.trongphan.flashsale_api.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "products")
public class Product implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    private String name;

    @Positive
    private BigDecimal price;

    @PositiveOrZero
    private Integer stock;

    @Positive
    private BigDecimal flashSalePrice;

    private LocalDateTime flashSaleStart;

    private LocalDateTime flashSaleEnd;

    @ManyToOne(fetch = FetchType.LAZY)
    private Category category;

    @Version
    private Long version;
}
