package com.example.testredis.controller;

import com.example.testredis.common.ApiResponse;
import com.example.testredis.domain.dto.request.OrderRequest;
import com.example.testredis.domain.dto.response.SaleOrderResponse;
import com.example.testredis.domain.dto.response.SaleOrderSimpleResponse;
import com.example.testredis.service.SaleOrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/sale/order")
public class SaleOrderController {


    private final SaleOrderService saleOrderService;

    @PostMapping("")
    public ApiResponse<SaleOrderSimpleResponse> saleOrder(
            @RequestBody @Valid OrderRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey // Bắt buộc client gửi lên, thiếu Spring tự trả 400
    ) {
        return ApiResponse.success(saleOrderService.createSaleOrder(request, idempotencyKey)) ;
    }

    @GetMapping("/{orderId}")
    public ApiResponse<SaleOrderResponse> getSaleOrder(@PathVariable Long orderId)
    {
        return ApiResponse.success(saleOrderService.getOrder(orderId)) ;
    }

}
