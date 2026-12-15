package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DictTypeTest {

    @Test
    void createShouldNormalizeAndDefaultActive() {
        DictType type = DictType.create(1L, " order_status ", "订单状态", "  订单状态说明  ");

        assertThat(type.getTypeCode()).isEqualTo("order_status");
        assertThat(type.getTypeName()).isEqualTo("订单状态");
        assertThat(type.getDescription()).isEqualTo("订单状态说明");
        assertThat(type.isSystemFlag()).isFalse();
        assertThat(type.active()).isTrue();
    }

    @Test
    void invalidCodeAndNameShouldBeRejected() {
        assertThatThrownBy(() -> DictType.create(1L, "Bad-Code", "名称", null))
                .isInstanceOf(ServiceException.class)
                .extracting(error -> ((ServiceException) error).getCode())
                .isEqualTo(ErrorCode.PARAM_INVALID.getCode());
        assertThatThrownBy(() -> DictType.create(1L, "valid_code", " ", null))
                .isInstanceOf(ServiceException.class);
    }

    @Test
    void systemTypeShouldRejectDeleteAndKeepCodeOnUpdate() {
        DictType system = DictType.restore(1L, "tenant_status", "租户状态", null, true, "ACTIVE");

        assertThatThrownBy(system::checkDeletable)
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("系统内置字典类型不允许删除");

        DictType renamed = system.updateProfile("租户启用状态", "新说明");
        assertThat(renamed.getTypeCode()).isEqualTo("tenant_status");
        assertThat(renamed.getTypeName()).isEqualTo("租户启用状态");
    }

    @Test
    void statusShouldOnlyAllowActiveOrDisabled() {
        DictType type = DictType.create(1L, "order_status", "订单状态", null);
        assertThat(type.changeStatus("disabled").active()).isFalse();
        assertThatThrownBy(() -> type.changeStatus("UNKNOWN"))
                .isInstanceOf(ServiceException.class);
    }
}
