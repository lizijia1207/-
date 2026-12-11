package com.skyagent.mapper;

import com.skyagent.domain.entity.OrderDetail;
import com.skyagent.domain.entity.TakeoutOrder;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 订单与订单明细查询 Mapper。
 */
public interface OrderMapper {

    List<TakeoutOrder> findRecentOrdersByUserId(@Param("userId") Long userId, @Param("limit") int limit);

    TakeoutOrder findByOrderNo(@Param("orderNo") String orderNo);

    List<OrderDetail> findDetailsByOrderId(@Param("orderId") Long orderId);
}
