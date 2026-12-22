package com.example.testredis.service;

import com.example.testredis.domain.dto.request.OrderRequest;
import com.example.testredis.domain.dto.response.SaleOrderResponse;
import com.example.testredis.domain.dto.response.SaleOrderSimpleResponse;

import java.util.Map;

public interface SaleOrderService {

    /**
     * Tạo đơn hàng Flash Sale từ Redis Stream (đảm bảo Idempotency & Atomic Transaction)
     *
     * @param orderCode  Mã đơn duy nhất (Idempotency-Key)
     * @param userId     ID người mua
     * @param itemQtyMap Map<productId, quantity> đã cộng dồn số lượng nếu trùng productId
     * @return true nếu xử lý thành công (hoặc đơn đã tồn tại từ trước), false nếu DB không đủ kho
     */

    Boolean createFlashSaleOrder(String orderCode, Long userId, Map<Long, Integer> itemsQtyMap);

    SaleOrderResponse getOrder(Long orderId);

    SaleOrderSimpleResponse createSaleOrder(OrderRequest request, String idempotencyKey);

    SaleOrderSimpleResponse updateSaleOrder(OrderRequest request);

    Void deleteSaleOrder(Long orderId);

}
