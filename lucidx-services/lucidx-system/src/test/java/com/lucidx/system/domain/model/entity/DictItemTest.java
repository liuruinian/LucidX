package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DictItemTest {

    @Test
    void createShouldTrimAndDefaultActive() {
        DictItem item = DictItem.create(1L, "order_status", " 待支付 ", " PENDING ", 2, " 待付款 ");

        assertThat(item.getLabel()).isEqualTo("待支付");
        assertThat(item.getValue()).isEqualTo("PENDING");
        assertThat(item.getRemark()).isEqualTo("待付款");
        assertThat(item.getSortNo()).isEqualTo(2);
        assertThat(item.active()).isTrue();
    }

    @Test
    void systemItemShouldRejectValueChangeAndDelete() {
        DictItem item = DictItem.restore(1L, "tenant_status", "启用", "ACTIVE", 1, "ACTIVE", null);

        assertThatThrownBy(() -> item.update("已启用", "ENABLED", 1, null, true))
                .isInstanceOf(ServiceException.class)
                .extracting(error -> ((ServiceException) error).getCode())
                .isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());
        assertThatThrownBy(() -> item.checkDeletable(true))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("系统内置字典项不允许删除");

        DictItem renamed = item.update("已启用", "ACTIVE", 2, "允许改名", true);
        assertThat(renamed.getLabel()).isEqualTo("已启用");
        assertThat(renamed.getValue()).isEqualTo("ACTIVE");
    }

    @Test
    void invalidSortAndStatusShouldBeRejected() {
        assertThatThrownBy(() -> DictItem.create(1L, "order_status", "待支付", "PENDING", -1, null))
                .isInstanceOf(ServiceException.class);
        DictItem item = DictItem.create(1L, "order_status", "待支付", "PENDING", 0, null);
        assertThatThrownBy(() -> item.changeStatus("UNKNOWN"))
                .isInstanceOf(ServiceException.class);
    }
}
