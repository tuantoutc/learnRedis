package com.example.testredis.domain.dto.response;


import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class SaleOrderResponse {
    private Long id;
    private LocalDateTime orderDate;
    private String customerName;
    private String customerPhone;
    private String customerEmail;
    private String customerAddress;
    private BigDecimal amountTotal;
    List<SaleOrderItemResponse> items;

}
