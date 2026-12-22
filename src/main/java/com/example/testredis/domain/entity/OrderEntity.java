package com.example.testredis.domain.entity;


import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "orders",
uniqueConstraints = {
        @UniqueConstraint(name = "uk_orders_order_code", columnNames = "order_code")
})
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class OrderEntity {


    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Dùng làm Idempotency-Key (lưu UUID từ Client gửi lên)
    @Column(name = "order_code", nullable = false, length = 64)
    private String orderCode;
    private LocalDateTime orderDate;
    private String customerName;
    private String customerPhone;
    private String customerEmail;
    private String customerAddress;
    private BigDecimal amountTotal;

    private Long userId;

    @OneToMany(mappedBy = "order", orphanRemoval = true, cascade = CascadeType.ALL)
    @Builder.Default
    private List<OrderItemEntity> orderItems = new ArrayList<>();

    // Helper method giúp đồng bộ 2 chiều cực kỳ quan trọng
    public void addItem(OrderItemEntity item) {
        orderItems.add(item);
        item.setOrder(this);
    }

    public void setOrderItems(List<OrderItemEntity> items) {
        this.orderItems.clear();
        if (items != null) {
            items.forEach(this::addItem);
        }
    }


}
