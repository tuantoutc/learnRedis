package com.example.testredis.config;

import com.example.testredis.consumer.FlashSaleStreamConsumer;
import com.example.testredis.service.impl.FlashSaleServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamMessageListenerContainer;
import org.springframework.data.redis.stream.Subscription;

import java.time.Duration;
import java.util.UUID;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class RedisStreamConfig {

    private final StringRedisTemplate stringRedisTemplate;
    private final FlashSaleStreamConsumer flashSaleStreamConsumer;

    @Bean(destroyMethod = "stop")
    public StreamMessageListenerContainer<String, MapRecord<String, String, String>> streamMessageListenerContainer(
            RedisConnectionFactory connectionFactory) {

        // 1. Tạo Stream và Consumer Group nếu chưa tồn tại trên Redis
        createConsumerGroupIfNotExists();

        // 2. Cấu hình Container lắng nghe Stream (poll mỗi 1 giây nếu hàng đợi đang trống)
        StreamMessageListenerContainer.StreamMessageListenerContainerOptions<String, MapRecord<String, String, String>> options =
                StreamMessageListenerContainer.StreamMessageListenerContainerOptions.builder()
                        .pollTimeout(Duration.ofSeconds(1))
                        .build();

        StreamMessageListenerContainer<String, MapRecord<String, String, String>> container =
                StreamMessageListenerContainer.create(connectionFactory, options);

        // 3. Đặt tên Consumer duy nhất cho mỗi instance ứng dụng
        String consumerName = "consumer-" + UUID.randomUUID().toString().substring(0, 8);

        // 4. Đăng ký nhận tin nhắn theo chế độ MANUAL ACK (dùng .receive thay vì .receiveAutoAck)
        // ReadOffset.lastConsumed() tương ứng ký tự '>' trong Redis: chỉ đọc tin nhắn mới chưa gửi cho Consumer nào
        Subscription subscription = container.receive(
                Consumer.from(FlashSaleStreamConsumer.GROUP_NAME, consumerName),
                StreamOffset.create(FlashSaleServiceImpl.ORDER_STREAM_KEY, ReadOffset.lastConsumed()),
                flashSaleStreamConsumer
        );

        container.start();
        log.info("[RedisStream] Đã khởi động Consumer '{}' thuộc Group '{}' lắng nghe Stream '{}'",
                consumerName, FlashSaleStreamConsumer.GROUP_NAME, FlashSaleServiceImpl.ORDER_STREAM_KEY);

        return container;
    }

    private void createConsumerGroupIfNotExists() {
        try {
            // Trong Spring Data Redis 3.x, createGroup tự kèm tham số MKSTREAM (tự tạo Stream nếu chưa có)
            stringRedisTemplate.opsForStream().createGroup(
                    FlashSaleServiceImpl.ORDER_STREAM_KEY,
                    ReadOffset.from("0-0"),
                    FlashSaleStreamConsumer.GROUP_NAME
            );
            log.info("[RedisStream] Đã tạo mới Consumer Group '{}'", FlashSaleStreamConsumer.GROUP_NAME);
        } catch (Exception e) {
            // Bỏ qua lỗi BUSYGROUP nếu Group đã được tạo ở lần chạy trước
            if (e.getMessage() != null && e.getMessage().contains("BUSYGROUP")) {
                log.info("[RedisStream] Consumer Group '{}' đã tồn tại, tiếp tục sử dụng",
                        FlashSaleStreamConsumer.GROUP_NAME);
            } else {
                log.warn("[RedisStream] Không thể tạo Consumer Group (có thể đã tồn tại): {}", e.getMessage());
            }
        }
    }
}