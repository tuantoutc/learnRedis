package com.example.testredis.mapper;


import com.example.testredis.domain.dto.response.SaleOrderItemResponse;
import com.example.testredis.domain.dto.response.SaleOrderResponse;
import com.example.testredis.domain.entity.OrderEntity;
import com.example.testredis.domain.entity.OrderItemEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface SaleOrderItemMapper {

    @Mapping(target = "product", ignore = true)
    SaleOrderItemResponse toSaleOrderItemResponse(OrderItemEntity orderItemEntity);

}
