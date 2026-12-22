package com.example.testredis.repository;

import com.example.testredis.domain.dto.response.IdNameResponse;
import com.example.testredis.domain.entity.ProductEntity;
import com.example.testredis.domain.record.ProductStock;
import jakarta.persistence.Id;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Repository
public interface ProductRepository extends JpaRepository<ProductEntity, Long> {

    @Query("SELECT p.id FROM ProductEntity p WHERE p.id > :lastId ORDER BY p.id ASC")
    List<Long> findNextIds(@Param("lastId") Long lastId, Pageable pageable);

    @Modifying
    @Query("UPDATE ProductEntity p SET p.stock = p.stock - :qty WHERE p.id = :id AND p.stock >= :qty")
    int decreaseStock(@Param("id") Long id, @Param("qty") Long qty);

    @Modifying
    @Query("UPDATE ProductEntity p SET p.stock = p.stock - :qty WHERE p.id = :id AND p.stock >= :qty")
    int deductStock(@Param("id") Long productId, @Param("qty") Long quantity);

    @Query("SELECT new com.example.testredis.domain.record.ProductStock(p.id,p.stock) FROM ProductEntity p WHERE p.id in :productIds")

    List<ProductStock> getProductIdAndStock( @Param("productIds") Set<Long> productIds);

    // ham default tra ve Map chuan xac va an toan
    default Map<Long, Long> getProductIdWithStock(Set<Long> productIds) {
        if(productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        return getProductIdAndStock(productIds).stream()
                .collect(Collectors.toMap(
                        ProductStock::id,
                        item-> item.stock() != null ? item.stock() : 0L
                ));
    }


    @Query("SELECT new com.example.testredis.domain.dto.response.IdNameResponse(p.id,p.name) FROM ProductEntity p WHERE p.id in :productIds")
    List<IdNameResponse> getProductIdAndName(@Param("productIds") Set<Long> productIds);
}
