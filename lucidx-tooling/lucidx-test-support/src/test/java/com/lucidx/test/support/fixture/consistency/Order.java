package com.lucidx.test.support.fixture.consistency;

import java.math.BigDecimal;

/**
 * 合规夹具：领域实体。
 */
public class Order {

    private Long id;

    private Integer quantity;

    private BigDecimal amount;

    private String remark;

    public Long getId() {
        return id;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getRemark() {
        return remark;
    }
}
