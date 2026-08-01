package com.trongphan.flashsale_api.dto.request;

import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderRequest {
    private Long userId;

    private Long productId;

    @Positive
    private int qty;
}
