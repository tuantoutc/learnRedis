package com.example.testredis.mapper;


import com.example.testredis.domain.dto.response.SaleOrderResponse;
import com.example.testredis.domain.entity.OrderEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface SaleOrderMapper {

    @Mapping(target = "items", ignore = true)
    SaleOrderResponse toSaleOrderResponse(OrderEntity orderEntity);

}
