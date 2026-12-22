package com.example.testredis.Exception;


import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(InsufficientStockException.class)
    public ResponseEntity<Map<String, Object>> handleInsufficientStock(InsufficientStockException ex) {
        Map<String, Object> body = Map.of(
                "error", "INSUFFICIENT_STOCK",
                "message", ex.getMessage(),
                "failedProductIds", ex.getFailedProductIds()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }


}
