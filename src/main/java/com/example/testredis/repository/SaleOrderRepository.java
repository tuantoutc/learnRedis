package com.example.testredis.repository;

import com.example.testredis.domain.entity.OrderEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SaleOrderRepository extends JpaRepository<OrderEntity, Long> {

    @EntityGraph(attributePaths = "orderItems")
    Optional<OrderEntity> getOrderWithItemById(Long orderId);

    // Kiểm tra Idempotency ở tầng ứng dụng trước khi trừ kho và insert
    boolean existsByOrderCode(String orderCode);


}
