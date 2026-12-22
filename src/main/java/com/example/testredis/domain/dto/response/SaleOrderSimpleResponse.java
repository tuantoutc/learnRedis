package com.example.testredis.domain.dto.response;

import java.io.Serializable;
import java.time.LocalDateTime;

public record SaleOrderSimpleResponse(
        String customerName,
        String response,
        LocalDateTime responseDate

) implements Serializable {
}
