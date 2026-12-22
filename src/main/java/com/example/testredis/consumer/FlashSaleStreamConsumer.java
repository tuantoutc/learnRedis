package com.example.testredis.consumer;

import com.example.testredis.service.SaleOrderService;
import com.example.testredis.service.impl.FlashSaleServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamListener;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class FlashSaleStreamConsumer implements StreamListener<String, MapRecord<String, String, String>> {

    public static final String GROUP_NAME = "flash-sale-group";

    private final SaleOrderService saleOrderService;
    private final StringRedisTemplate stringRedisTemplate;

    @Override
    public void onMessage(MapRecord<String, String, String> message) {
        Map<String, String> body = message.getValue();
        String orderCode = body.get("orderId");
        Long userId = Long.valueOf(body.get("userId"));
        String itemsStr = body.get("items"); // VD: "1:2,5:1"

        try {
            // 1. Parse chuỗi items thành Map<productId, quantity>
            Map<Long, Integer> itemQtyMap = parseItems(itemsStr);

            // 2. Gọi Service xử lý (đã có @Transactional và kiểm tra existsByOrderCode bên trong)
            boolean isSuccess = saleOrderService.createFlashSaleOrder(orderCode, userId, itemQtyMap);

            if (isSuccess) {
                // Transaction DB đã commit thành công -> Manual ACK
                acknowledge(message);
            } else {
                // Lỗi nghiệp vụ (lệch tồn kho Redis vs DB -> DB hết hàng)
                // TODO: Hoàn kho lại lên Redis hoặc lưu vào bảng failed_orders để đối soát
                log.error("[Consumer] Lệch tồn kho Redis/DB cho orderCode={}, items={}", orderCode, itemsStr);
                acknowledge(message); // Vẫn ACK để không kẹt vĩnh viễn trong Pending List (PEL)
            }

        } catch (DataIntegrityViolationException e) {
            // Đụng độ UNIQUE constraint (order_code) do 2 Consumer xử lý cùng 1 message song song
            // Nghĩa là luồng kia đã lưu đơn này thành công rồi -> ACK luôn để đóng message
            log.info("[Consumer] Đơn orderCode={} đã được luồng khác lưu thành công (UNIQUE).", orderCode);
            acknowledge(message);

        } catch (Exception e) {
            // Lỗi hệ thống (DB mất kết nối, deadlock, timeout...)
            // KHÔNG gọi ACK để message nằm lại trong Pending Entries List (PEL) chờ Retry/XAUTOCLAIM
            log.error("[Consumer] Lỗi hệ thống khi xử lý orderCode={}, messageId={}", orderCode, message.getId(), e);
        }
    }

    /**
     * Chuyển chuỗi "1:2,5:1" thành Map {1L -> 2, 5L -> 1}
     */
    private Map<Long, Integer> parseItems(String itemsStr) {
        Map<Long, Integer> map = new HashMap<>();
        if (itemsStr == null || itemsStr.isBlank()) {
            return map;
        }
        String[] pairs = itemsStr.split(",");
        for (String pair : pairs) {
            String[] parts = pair.split(":");
            if (parts.length == 2) {
                Long productId = Long.valueOf(parts[0].trim());
                Integer qty = Integer.valueOf(parts[1].trim());
                map.merge(productId, qty, Integer::sum);
            }
        }
        return map;
    }

    private void acknowledge(MapRecord<String, String, String> message) {
        stringRedisTemplate.opsForStream().acknowledge(
                FlashSaleServiceImpl.ORDER_STREAM_KEY,
                GROUP_NAME,
                message.getId()
        );
    }
}
