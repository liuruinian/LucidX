package com.lucidx.test.support.fixture.consistency;

import java.math.BigDecimal;

/**
 * 合规夹具：与 {@link Order} 字段类型完全一致。
 */
public class OrderDO {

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
