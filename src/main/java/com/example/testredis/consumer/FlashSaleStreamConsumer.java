package com.example.testredis.consumer;

import com.example.testredis.repository.ProductRepository;
import com.example.testredis.service.impl.FlashSaleServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class FlashSaleStreamConsumer implements StreamListener<String, MapRecord<String, String, String>> {

    public static final String GROUP_NAME = "flash-sale-group";

    private final ProductRepository productRepository;
    private final StringRedisTemplate stringRedisTemplate;
    private final TransactionTemplate transactionTemplate;

    @Override
    public void onMessage(MapRecord<String, String, String> message) {
        Map<String, String> body = message.getValue();
        String orderId = body.get("orderId");
        Long productId = Long.valueOf(body.get("productId"));
        Long userId = Long.valueOf(body.get("userId"));
        Long quantity = Long.valueOf(body.get("quantity"));

        try {
            // 1. Mở Transaction thủ công để ghi DB và đảm bảo commit xong trước khi ACK
            Boolean isSuccess = transactionTemplate.execute(status -> {
                int updatedRows = productRepository.deductStock(productId, quantity);
                if (updatedRows == 0) {
                    log.warn("[Consumer] DB không đủ kho cho orderId={}, productId={}, qty={}",
                            orderId, productId, quantity);
                    // TODO: Hoàn kho lại Redis hoặc ghi nhận đơn hàng thất bại
                    return false;
                }

                // TODO: Sau này bạn sẽ lưu bản ghi vào bảng Order (với cột orderId UNIQUE để chống xử lý trùng)
                log.debug("[Consumer] Đã trừ kho DB thành công: orderId={}, userId={}, productId={}, qty={}",
                        orderId, userId, productId, quantity);
                return true;
            });

            // 2. Manual ACK: Chỉ báo cho Redis Stream biết "đã xử lý xong" sau khi Transaction DB đã commit
            // Nếu app sập ở bước 1, message vẫn nằm trong Pending Entries List (PEL) để xử lý lại
            if (Boolean.TRUE.equals(isSuccess)) {
                stringRedisTemplate.opsForStream().acknowledge(
                        FlashSaleServiceImpl.ORDER_STREAM_KEY,
                        GROUP_NAME,
                        message.getId()
                );
            }

        } catch (Exception e) {
            // Không gọi ACK khi có lỗi DB (mất kết nối, deadlock...) để giữ message lại trong Pending List
            log.error("[Consumer] Lỗi xử lý đơn hàng orderId={}, messageId={}", orderId, message.getId(), e);
        }
    }
}
