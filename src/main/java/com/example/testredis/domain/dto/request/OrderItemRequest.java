package com.example.testredis.domain.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record OrderItemRequest
        (
        @NotNull
        Long productId,
        @Min(1)
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal totalPrice
) {
}
