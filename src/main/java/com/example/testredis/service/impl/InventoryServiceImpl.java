package com.example.testredis.service.impl;

import com.example.testredis.Exception.InsufficientStockException;
import com.example.testredis.service.InventoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;


@Service
@RequiredArgsConstructor
public class InventoryServiceImpl implements InventoryService {
    private final JdbcTemplate jdbcTemplate;

    @Transactional
    @Override
    public void decreaseStockBatch(Map<Long, Integer> productToQty) {
        if (productToQty == null || productToQty.isEmpty()) {
            return;
        }
        // sort key( productId) asc tranh deadlock in posgreSql
        List<Map.Entry<Long, Integer>> sortedEntries = productToQty.entrySet()
                .stream()
                .sorted(Map.Entry.comparingByKey())
                .toList();
        // 2. Lưu ý: Đổi "products" thành tên bảng thực tế của ProductEntity trong Postgres
        String sql = "UPDATE product SET stock = stock - ? WHERE id = ? AND stock >= ?";

        int[] updateCounts = jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues( PreparedStatement ps, int i) throws SQLException {
                Map.Entry<Long, Integer> entry = sortedEntries.get(i);
                long productId = entry.getKey();
                long qtyToDecrease = entry.getValue();

                ps.setLong(1, qtyToDecrease);
                ps.setLong(2, productId);
                ps.setLong(3, qtyToDecrease);
            }

            @Override
            public int getBatchSize() {
                return sortedEntries.size();
            }
        });
        // 3. Kiểm tra và gom tất cả ID bị thiếu hàng
        List<Long> failedProductIds = new ArrayList<>();
        for (int i = 0; i < updateCounts.length; i++) {
            // Trong PostgreSQL JDBC, số dòng cập nhật thành công là 1, thất bại (không đủ stock) là 0
            if (updateCounts[i] == 0) {
                failedProductIds.add(sortedEntries.get(i).getKey());
            }
        }
        // 4. Nếu có ít nhất 1 sản phẩm thiếu hàng -> Ném lỗi để @Transactional tự động Rollback toàn bộ
        if (!failedProductIds.isEmpty()) {
            throw new InsufficientStockException("Không đủ tồn kho cho các sản phẩm ID: " + failedProductIds, failedProductIds);
        }

    }
}
