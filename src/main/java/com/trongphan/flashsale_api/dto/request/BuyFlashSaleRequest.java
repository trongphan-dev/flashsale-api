package com.trongphan.flashsale_api.dto.request;

import jakarta.validation.constraints.NotNull;

public record BuyFlashSaleRequest(
        @NotNull(message = "User ID không được để trống") Long userId
) {
}
