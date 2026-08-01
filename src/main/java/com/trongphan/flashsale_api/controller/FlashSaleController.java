package com.trongphan.flashsale_api.controller;

import com.trongphan.flashsale_api.dto.request.BuyFlashSaleRequest;
import com.trongphan.flashsale_api.service.FlashSaleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/flash-sales")
@RequiredArgsConstructor
public class FlashSaleController {

    private final FlashSaleService flashSaleService;

    @PostMapping("/{id}/buy")
    public ResponseEntity<String> buy(
            @PathVariable("id") Long id,
            @Valid @RequestBody BuyFlashSaleRequest request) {
        Long orderId = flashSaleService.buy(id, request.userId());
        return ResponseEntity.ok("Order successfully! order id: " + orderId);
    }
}
