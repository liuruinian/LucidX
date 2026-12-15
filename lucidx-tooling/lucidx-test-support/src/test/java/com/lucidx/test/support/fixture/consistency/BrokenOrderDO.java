package com.lucidx.test.support.fixture.consistency;

import java.math.BigDecimal;

/**
 * 违规夹具：与 {@link BrokenOrder} 的 {@code quantity} 类型不一致。
 */
public class BrokenOrderDO {

    private Long id;

    private Integer quantity;

    private BigDecimal amount;

    public Long getId() {
        return id;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
