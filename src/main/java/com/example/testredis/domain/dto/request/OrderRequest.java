package com.example.testredis.domain.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderRequest(

        LocalDateTime orderDate,
        Long userId,
        @NotBlank
        String customerName,
        @NotBlank
        String customerPhone,
        @NotBlank @Email
        String customerEmail,
        @NotBlank
        String customerAddress,
        BigDecimal amountTotal,
        @NotNull @Valid
        List<OrderItemRequest> items
) {
}
