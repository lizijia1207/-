package com.skyagent.domain.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 外卖订单实体（对应 orders 表）。
 */
public class TakeoutOrder {

    private Long id;
    private String orderNo;
    private Long userId;
    private Integer status;
    private BigDecimal amount;
    private String address;
    private String remark;
    private LocalDateTime createTime;
    private String estimatedDeliveryTime;

    public String getStatusText() {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case 1 -> "待付款";
            case 2 -> "待接单";
            case 3 -> "已接单";
            case 4 -> "派送中";
            case 5 -> "已完成";
            case 6 -> "已取消";
            default -> "未知(" + status + ")";
        };
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public String getEstimatedDeliveryTime() {
        return estimatedDeliveryTime;
    }

    public void setEstimatedDeliveryTime(String estimatedDeliveryTime) {
        this.estimatedDeliveryTime = estimatedDeliveryTime;
    }
}
