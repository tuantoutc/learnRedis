package com.example.testredis.controller;

import com.example.testredis.common.ApiResponse;
import com.example.testredis.domain.dto.request.OrderRequest;
import com.example.testredis.domain.dto.response.SaleOrderSimpleResponse;
import com.example.testredis.domain.record.FlashSaleRequest;
import com.example.testredis.domain.record.FlashSaleResponse;
import com.example.testredis.service.FlashSaleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/flash-sale")
public class FlashSaleController {


    private final FlashSaleService flashSaleService;

    @PostMapping("/sale-product")
    public ApiResponse<SaleOrderSimpleResponse> flashSale(
            @RequestBody @Valid OrderRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey // Bắt buộc client gửi lên, thiếu Spring tự trả 400
    ) {
        return ApiResponse.success(flashSaleService.sale(request, idempotencyKey));
    }


    @PutMapping("/reset-stock")
    public ApiResponse<String> resetStock( @NotNull @RequestParam(value = "productId")  Long productId) {
        return ApiResponse.success(flashSaleService.resetStockFlashSale(productId));
    }




}
