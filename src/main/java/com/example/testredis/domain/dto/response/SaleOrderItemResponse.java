package com.example.testredis.domain.dto.response;


import lombok.Data;

import java.math.BigDecimal;

@Data
public class SaleOrderItemResponse {
    private Long id;
    private Long orderId;
    private IdNameResponse product;
    private Integer quantity;
    private BigDecimal unitPrice;
    private BigDecimal totalPrice;
}
