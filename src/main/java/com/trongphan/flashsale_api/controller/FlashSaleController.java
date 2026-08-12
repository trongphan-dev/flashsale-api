package com.trongphan.flashsale_api.controller;

import com.trongphan.flashsale_api.dto.request.BuyFlashSaleRequest;
import com.trongphan.flashsale_api.service.FlashSaleService;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/flash-sales")
@RequiredArgsConstructor
@OpenAPIDefinition(info = @Info(title = "Flash Sale API", version = "v1"))
public class FlashSaleController {

    private final FlashSaleService flashSaleService;

    @Operation(summary = "Mua 1 suất flash sale")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Mua thành công"),
            @ApiResponse(responseCode = "409", description = "Hết hàng (sold out)"),
            @ApiResponse(responseCode = "404", description = "Sale không tồn tại")
    })
    @PostMapping("/{id}/buy")
    public ResponseEntity<String> buy(
            @PathVariable("id") Long id,
            @Valid @RequestBody BuyFlashSaleRequest request) {
        Long orderId = flashSaleService.buyPessimistic(id, request.userId());
        return ResponseEntity.ok("Order successfully! order id: " + orderId);
    }
}
