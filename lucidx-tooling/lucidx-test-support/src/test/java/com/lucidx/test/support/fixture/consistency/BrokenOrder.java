package com.lucidx.test.support.fixture.consistency;

import java.math.BigDecimal;

/**
 * 违规夹具：金额字段用 {@code int}，而 DataObject 用 {@code Integer}。
 */
public class BrokenOrder {

    private Long id;

    private int quantity;

    private BigDecimal amount;

    public Long getId() {
        return id;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
