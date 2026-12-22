package com.example.testredis.service.impl;

import com.example.testredis.domain.dto.request.OrderItemRequest;
import com.example.testredis.domain.dto.request.OrderRequest;
import com.example.testredis.domain.dto.response.IdNameResponse;
import com.example.testredis.domain.dto.response.SaleOrderItemResponse;
import com.example.testredis.domain.dto.response.SaleOrderResponse;
import com.example.testredis.domain.dto.response.SaleOrderSimpleResponse;
import com.example.testredis.domain.entity.OrderEntity;
import com.example.testredis.domain.entity.OrderItemEntity;
import com.example.testredis.domain.entity.ProductEntity;
import com.example.testredis.mapper.SaleOrderItemMapper;
import com.example.testredis.mapper.SaleOrderMapper;
import com.example.testredis.repository.ProductRepository;
import com.example.testredis.repository.SaleOrderRepository;
import com.example.testredis.service.InventoryService;
import com.example.testredis.service.SaleOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;


@Slf4j
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class SaleOrderServiceImpl implements SaleOrderService {


    private final SaleOrderRepository saleOrderRepository;

    //    private final SaleOrderItemRepository saleOrderItemRepository;
    private final ProductRepository productRepository;
    private final InventoryService inventoryService;
    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;

    @Override
    @Transactional
    public SaleOrderSimpleResponse createSaleOrder(OrderRequest request, String idempotencyKey) {

        //find idempotency-key in db: case user double submit
        boolean isExists = saleOrderRepository.existsByOrderCode(idempotencyKey);
        if (isExists) {
            return new SaleOrderSimpleResponse(
                    request.customerName(),
                    "Sale order already exists",
                    LocalDateTime.now());
        }

        // add item for sale order
        if (request.items().isEmpty()) {
            throw new RuntimeException("item is empty");
        }
        List<OrderItemRequest> items = request.items();

        // get map product with quantity from list items in order and sum:
        // line 1 product A buy 1, line 2 product A buy 2
        // -> sum product A buy 3
        Map<Long, Integer> productQtyMap = items.stream()
                .collect(Collectors.toMap(
                        OrderItemRequest::productId,
                        OrderItemRequest::quantity,
                        Integer::sum
                ));

        // process stock product to update in database
        // 2. Gọi hàm void trừ kho:
        // - Nếu đủ hàng: chạy tiếp xuống bước 3.
        // - Nếu thiếu hàng: tự ném InsufficientStockException -> Rollback toàn bộ -> GlobalExceptionHandler bắt lỗi trả về 409.
        inventoryService.decreaseStockBatch(productQtyMap);

        BigDecimal finalTotalAmout = checkLogicAmountTotal(request);
        if (finalTotalAmout == null) {
            throw new IllegalStateException("Giá sản phẩm đã thay đổi, vui lòng kiểm tra lại đơn hàng");
        }

        List<OrderItemEntity> itemEntities = new ArrayList<>();
        items.forEach(item -> itemEntities.add(OrderItemEntity.builder()
                .productId(item.productId())
                .quantity(item.quantity())
                .unitPrice(item.unitPrice())
                .totalPrice(item.totalPrice())
                .build()));

        OrderEntity orderEntity = OrderEntity.builder()
                .orderDate(request.orderDate())
                .customerName(request.customerName())
                .customerPhone(request.customerPhone())
                .customerEmail(request.customerEmail())
                .customerAddress(request.customerAddress())
                .amountTotal(finalTotalAmout)
                .orderCode(idempotencyKey)
                .build();
        orderEntity.setOrderItems(itemEntities);
        saleOrderRepository.save(orderEntity);
        return new SaleOrderSimpleResponse(
                request.customerName(),
                "success",
                request.orderDate());
    }

    private BigDecimal checkLogicAmountTotal(OrderRequest request) {
        BigDecimal amountTotalExpected = request.amountTotal();
        List<OrderItemRequest> items = request.items();
        BigDecimal totalLine = BigDecimal.ZERO;
        for (OrderItemRequest item : items) {
            totalLine = totalLine.add(item.unitPrice().multiply(BigDecimal.valueOf(item.quantity())));
        }

        if (amountTotalExpected != null && amountTotalExpected.compareTo(totalLine) != 0) {
            return null;
        }
        return totalLine;
    }

    @Override
    public SaleOrderSimpleResponse updateSaleOrder(OrderRequest request) {
        return null;
    }

    @Override
    public SaleOrderResponse getOrder(Long orderId) {
        Optional<OrderEntity> currentOrder = saleOrderRepository.getOrderWithItemById(orderId);
        if (currentOrder.isEmpty()) {
            throw new RuntimeException("Order not found");
        }
        OrderEntity orderEntity = currentOrder.get();
        SaleOrderResponse saleOrderResponse = saleOrderMapper.toSaleOrderResponse(orderEntity);
        // map item to response
        List<SaleOrderItemResponse> itemResponses = saleOrderItemsToResponse(orderEntity);
        if (itemResponses.isEmpty()) {
            throw new RuntimeException("Order items not found");
        }
        saleOrderResponse.setItems(itemResponses);
        return saleOrderResponse;
    }

    private List<SaleOrderItemResponse> saleOrderItemsToResponse(OrderEntity orderEntity) {
        List<OrderItemEntity> orderItems = orderEntity.getOrderItems();
        if (orderItems == null || orderItems.isEmpty()) {
            throw new RuntimeException("item is empty");
        }
        Set<Long> productIds = orderItems.stream()
                .map(OrderItemEntity::getProductId)
                .collect(Collectors.toSet());
        if (productIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<IdNameResponse> productNames = productRepository.getProductIdAndName(productIds);
        Map<Long, IdNameResponse> productNameById = productNames.stream()
                .collect(Collectors.toMap(
                        IdNameResponse::getId,
                        Function.identity()
                ));
        return orderItems.stream()
                .map(item -> {
                    SaleOrderItemResponse saleOrderItemResponse = saleOrderItemMapper.toSaleOrderItemResponse(item);
                    saleOrderItemResponse.setProduct(
                            productNameById.getOrDefault(item.getProductId(),
                                    new IdNameResponse(item.getProductId(), null)));
                    return saleOrderItemResponse;
                }).toList();

    }

    @Override
    public Void deleteSaleOrder(Long orderId) {
        return null;
    }


    @Override
    @Transactional // Bọc toàn bộ: kiểm tra trùng -> trừ kho DB -> tính tiền -> lưu Order + OrderItem
    public Boolean createFlashSaleOrder(String orderCode, Long userId, Map<Long, Integer> itemsQtyMap) {
        // 1. Idempotency check( L1 bao ve o java)
        // if order exist (by Consumer retry after app crack before ack) -> return true for ACK
        if (saleOrderRepository.existsByOrderCode(orderCode)) {
            log.info("[FlashSale] Đơn hàng orderCode={} đã tồn tại trong DB, bỏ qua.", orderCode);
            return true;
        }

        if (itemsQtyMap == null || itemsQtyMap.isEmpty()) {
            log.warn("[FashSale] Danh sach san pham rong cho orderCode={}", orderCode);
            return false;
        }

        // tru kho DB cho toan bo san pham trong don hang bang ham batch
        // (Nếu thiếu hàng và ném InsufficientStockException -> Transaction tự rollback)
        try {
            inventoryService.decreaseStockBatch(itemsQtyMap);
        } catch (Exception e) {
            log.warn("[FlashSale] Không đủ tồn kho DB cho orderCode={}, lý do: {}", orderCode, e.getMessage());
            return false;
        }

        // 3. Get price from DB to calculated the order
        Set<Long> productIds = itemsQtyMap.keySet();
        List<ProductEntity> products = productRepository.findAllById(productIds);
        Map<Long, ProductEntity> productById = products.stream()
                .collect(Collectors.toMap(
                        ProductEntity::getId,
                        Function.identity()));

        // 4 ta danh sach orderItem va calculated
        List<OrderItemEntity> itemEntities = new ArrayList<>();
        BigDecimal amountTotal = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> entry : itemsQtyMap.entrySet()) {
            long productId = entry.getKey();
            int quantity = entry.getValue();
            ProductEntity productEntity = productById.get(productId);
            if (productEntity == null) {
                throw new RuntimeException("Product not found");
            }
            Double unitPrice = productEntity.getPrice();
            BigDecimal totalLine = BigDecimal.valueOf(quantity * unitPrice);
            amountTotal = amountTotal.add(totalLine);
            itemEntities.add(OrderItemEntity.builder()
                    .productId(productId)
                    .quantity(quantity)
                    .totalPrice(totalLine)
                    .unitPrice(BigDecimal.valueOf(unitPrice))
                    .build());
        }
        // create orderEntity gan orderCode ( co Unique constraint lam lop bao ve 2 )
        OrderEntity orderEntity = OrderEntity.builder()
                .orderCode(orderCode)
                .orderDate(LocalDateTime.now())
                .customerName("aa")
                .customerPhone("64489489")
                .customerEmail("trannguyen@gmail.com")
                .amountTotal(amountTotal)
                .userId(1999L)
                .build();
        orderEntity.setOrderItems(itemEntities);
        // Nếu 2 luồng Consumer đụng nhau tại đúng 1 mili-giây -> DB ném DataIntegrityViolationException ở đây
        saleOrderRepository.save(orderEntity);
        log.info("[FlashSale] Lưu đơn hàng thành công: orderCode={}, total={}", orderCode, amountTotal);
        return true;
    }

}
