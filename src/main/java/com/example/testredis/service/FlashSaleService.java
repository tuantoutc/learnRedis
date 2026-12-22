package com.example.testredis.service;

import com.example.testredis.domain.dto.request.OrderRequest;
import com.example.testredis.domain.dto.response.SaleOrderSimpleResponse;

public interface FlashSaleService {

    SaleOrderSimpleResponse sale(OrderRequest request, String idempotencyKey);

    String resetStockFlashSale(Long productId);

}
