package com.skyagent.tool;

import com.skyagent.agent.annotation.AgentTool;
import com.skyagent.agent.annotation.ToolParam;
import com.skyagent.domain.entity.Dish;
import com.skyagent.domain.entity.OrderDetail;
import com.skyagent.domain.entity.TakeoutOrder;
import com.skyagent.mapper.DishMapper;
import com.skyagent.mapper.OrderMapper;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 1.3.2 真实只读业务工具集（全部通过 MyBatis 查询 MySQL 数据库）。
 *
 * 重点体会解耦优势：把 1.2 的内存假数据换成真实 MySQL 查询，
 * ReActAgentEngine 和 ToolRegistry 一行代码都不用改！
 */
@Component
public class TakeoutReadTools {

    private final DishMapper dishMapper;
    private final OrderMapper orderMapper;

    public TakeoutReadTools(DishMapper dishMapper, OrderMapper orderMapper) {
        this.dishMapper = dishMapper;
        this.orderMapper = orderMapper;
    }

    @AgentTool(
            name = "query_dish",
            description = "根据菜品名称关键词查询数据库中的菜品详情，包括价格、分类、辣度、月销量、简介和是否在售"
    )
    public Map<String, Object> queryDish(
            @ToolParam(name = "dishName", description = "菜品名称关键词，例如：水煮鱼、宫保鸡丁、茄子")
            String dishName
    ) {
        List<Dish> dishes = dishMapper.findByNameLike(dishName.trim());
        if (dishes.isEmpty()) {
            return Map.of(
                    "found", false,
                    "message", "菜单中未找到名称包含「" + dishName + "」的菜品",
                    "availableCategories", dishMapper.listCategoryNames()
            );
        }

        List<Map<String, Object>> items = dishes.stream().map(this::toDishView).toList();
        return Map.of("found", true, "count", items.size(), "dishes", items);
    }

    @AgentTool(
            name = "search_dishes",
            description = "按菜品分类、最高价格、辣度口味或是否在售动态筛选菜单，结果按月销量从高到低排序，适合推荐菜品或按预算点菜"
    )
    public Map<String, Object> searchDishes(
            @ToolParam(name = "categoryName", description = "菜品分类名称，如：川湘热菜、家常小炒、清爽素菜、主食饮品，不传则不限分类", required = false)
            String categoryName,
            @ToolParam(name = "maxPrice", description = "最高价格上限（单位：元），不传则不限价格", required = false)
            BigDecimal maxPrice,
            @ToolParam(name = "spicy", description = "辣度要求，可选值：不辣、微辣、中辣、重辣，不传则不限辣度", required = false)
            String spicy,
            @ToolParam(name = "onlyAvailable", description = "是否只看在售菜品，默认 true", required = false)
            Boolean onlyAvailable
    ) {
        boolean filterAvailable = (onlyAvailable == null) || onlyAvailable;
        List<Dish> dishes = dishMapper.searchDishes(
                categoryName != null ? categoryName.trim() : null,
                maxPrice,
                spicy != null ? spicy.trim() : null,
                filterAvailable
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("count", dishes.size());
        result.put("dishes", dishes.stream().map(this::toDishView).toList());
        result.put("availableCategories", dishMapper.listCategoryNames());
        return result;
    }

    @AgentTool(
            name = "query_user_orders",
            description = "根据用户 ID 查询该用户最近的外卖订单列表，包含订单状态、菜品明细、总金额、配送地址和预计送达时间"
    )
    public Map<String, Object> queryUserOrders(
            @ToolParam(name = "userId", description = "用户 ID，例如 1001")
            Long userId,
            @ToolParam(name = "limit", description = "最多返回最近几笔订单，默认 3，最大 10", required = false)
            Integer limit
    ) {
        int safeLimit = (limit == null || limit <= 0) ? 3 : Math.min(limit, 10);
        List<TakeoutOrder> orders = orderMapper.findRecentOrdersByUserId(userId, safeLimit);

        if (orders.isEmpty()) {
            return Map.of("found", false, "message", "未查询到用户 " + userId + " 的订单记录");
        }

        List<Map<String, Object>> orderViews = orders.stream().map(this::toOrderView).toList();
        return Map.of("found", true, "count", orderViews.size(), "orders", orderViews);
    }

    @AgentTool(
            name = "query_order_by_no",
            description = "根据精确订单号查询单笔订单的完整状态、配送进度、备注和菜品明细"
    )
    public Map<String, Object> queryOrderByNo(
            @ToolParam(name = "orderNo", description = "订单编号，例如 SKY20261211001")
            String orderNo
    ) {
        TakeoutOrder order = orderMapper.findByOrderNo(orderNo.trim());
        if (order == null) {
            return Map.of("found", false, "message", "未查询到订单号为 " + orderNo + " 的订单");
        }
        return Map.of("found", true, "order", toOrderView(order));
    }

    private Map<String, Object> toDishView(Dish dish) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", dish.getId());
        view.put("name", dish.getName());
        view.put("category", dish.getCategoryName());
        view.put("price", dish.getPrice());
        view.put("spicy", dish.getSpicyLevel());
        view.put("status", dish.getStatusText());
        view.put("monthlySales", dish.getMonthlySales());
        view.put("description", dish.getDescription());
        return view;
    }

    private Map<String, Object> toOrderView(TakeoutOrder order) {
        List<OrderDetail> details = orderMapper.findDetailsByOrderId(order.getId());
        List<String> itemSummaries = details.stream()
                .map(d -> d.getDishName() + " x" + d.getQuantity() + " (¥" + d.getUnitPrice() + ")")
                .toList();

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("orderNo", order.getOrderNo());
        view.put("userId", order.getUserId());
        view.put("status", order.getStatusText());
        view.put("amount", order.getAmount());
        view.put("items", itemSummaries);
        view.put("address", order.getAddress());
        view.put("remark", order.getRemark());
        view.put("createTime", order.getCreateTime() != null ? order.getCreateTime().toString() : null);
        view.put("estimatedDeliveryTime", order.getEstimatedDeliveryTime());
        return view;
    }
}
