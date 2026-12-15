package com.lucidx.test.support.consistency;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Entity / DataObject 一致性校验的通用测试基类。
 *
 * <p>业务模块（以及代码生成器产出的域测试）继承它并给出配对表即可：</p>
 *
 * <pre>{@code
 * class DemoOrderConsistencyTest extends EntityDataObjectConsistencyTest {
 *     @Override
 *     protected Map<Class<?>, Class<?>> entityToDataObjectPairs() {
 *         return Map.of(DemoOrder.class, DemoOrderDO.class);
 *     }
 * }
 * }</pre>
 */
public abstract class EntityDataObjectConsistencyTest {

    /**
     * Entity ↔ DataObject 配对；一个 Entity 只配一个 DO。
     */
    protected abstract Map<Class<?>, Class<?>> entityToDataObjectPairs();

    @Test
    @DisplayName("Entity 与 DataObject 同名字段类型完全一致")
    void entityAndDataObjectShouldShareFieldTypes() {
        Map<Class<?>, Class<?>> pairs = entityToDataObjectPairs();

        assertThat(pairs).as("必须至少登记一对 Entity/DataObject").isNotEmpty();
        pairs.forEach(EntityDataObjectConsistency::assertConsistent);
    }
}
