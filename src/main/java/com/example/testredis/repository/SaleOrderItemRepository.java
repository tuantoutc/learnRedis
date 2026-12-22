package com.example.testredis.repository;

import com.example.testredis.domain.entity.OrderItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SaleOrderItemRepository extends JpaRepository<OrderItemEntity, Long> {
}
