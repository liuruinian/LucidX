package com.lucidx.test.support.consistency;

import com.lucidx.test.support.fixture.consistency.BrokenOrder;
import com.lucidx.test.support.fixture.consistency.BrokenOrderDO;
import com.lucidx.test.support.fixture.consistency.Order;
import com.lucidx.test.support.fixture.consistency.OrderDO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Entity/DataObject 一致性校验")
class EntityDataObjectConsistencyRulesTest {

    @Test
    @DisplayName("字段类型一致时通过")
    void shouldPassWhenTypesMatch() {
        assertThatCode(() -> EntityDataObjectConsistency.assertConsistent(Order.class, OrderDO.class))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("int 与 Integer 视为不同，必须报错并指出字段名")
    void shouldFailWhenPrimitiveDiffersFromWrapper() {
        assertThatThrownBy(() -> EntityDataObjectConsistency.assertConsistent(BrokenOrder.class, BrokenOrderDO.class))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("quantity")
                .hasMessageContaining("int")
                .hasMessageContaining("Integer");
    }

    @Test
    @DisplayName("compare 返回结构化问题清单")
    void compareShouldReturnProblems() {
        assertThat(EntityDataObjectConsistency.compare(Order.class, OrderDO.class)).isEmpty();
        assertThat(EntityDataObjectConsistency.compare(BrokenOrder.class, BrokenOrderDO.class)).hasSize(1);
    }

    @Test
    @DisplayName("严格模式要求 DataObject 覆盖 Entity 全部实例字段")
    void strictModeShouldRequireAllFields() {
        assertThatCode(() -> EntityDataObjectConsistency.assertConsistentAndComplete(Order.class, OrderDO.class))
                .doesNotThrowAnyException();

        // Order.remark 在 BrokenOrderDO 中不存在，严格模式下必须失败
        assertThatThrownBy(() -> EntityDataObjectConsistency.assertConsistentAndComplete(Order.class, BrokenOrderDO.class))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("remark");
    }

    @Test
    @DisplayName("静态字段不参与比对")
    void staticFieldsShouldBeIgnored() {
        assertThat(EntityDataObjectConsistency.instanceFieldTypes(Order.class))
                .containsKeys("id", "quantity", "amount", "remark")
                .doesNotContainKey("serialVersionUID");
    }
}
