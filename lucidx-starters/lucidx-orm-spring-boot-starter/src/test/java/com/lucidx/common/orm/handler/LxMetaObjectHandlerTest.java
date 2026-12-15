package com.lucidx.common.orm.handler;

import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("审计字段自动填充")
class LxMetaObjectHandlerTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-14T08:30:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

    @Test
    @DisplayName("插入时填充创建人、创建时间、更新人与删除标记")
    void insertShouldFillAuditFields() {
        DemoEntity entity = new DemoEntity();

        handler("alice").insertFill(metaObject(entity));

        assertThat(entity.getCreatedBy()).isEqualTo("alice");
        assertThat(entity.getUpdatedBy()).isEqualTo("alice");
        assertThat(entity.getCreatedAt()).isEqualTo(OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC));
        assertThat(entity.getUpdatedAt()).isEqualTo(OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC));
        assertThat(entity.getDelFlag()).isEqualTo("0");
    }

    @Test
    @DisplayName("业务已显式赋值的字段不被覆盖")
    void shouldNotOverrideExplicitValues() {
        DemoEntity entity = new DemoEntity();
        entity.setCreatedBy("manual");
        entity.setDelFlag("1");

        handler("alice").insertFill(metaObject(entity));

        assertThat(entity.getCreatedBy()).isEqualTo("manual");
        assertThat(entity.getDelFlag()).isEqualTo("1");
        // 未赋值的字段仍然被填充
        assertThat(entity.getCreatedAt()).isNotNull();
    }

    @Test
    @DisplayName("更新时只填充更新人与更新时间")
    void updateShouldFillOnlyUpdateFields() {
        DemoEntity entity = new DemoEntity();

        handler("bob").updateFill(metaObject(entity));

        assertThat(entity.getUpdatedBy()).isEqualTo("bob");
        assertThat(entity.getUpdatedAt()).isNotNull();
        assertThat(entity.getCreatedBy()).isNull();
        assertThat(entity.getCreatedAt()).isNull();
    }

    @Test
    @DisplayName("没有审计主体时（定时任务场景）不写审计人，但时间照填")
    void shouldSkipAuditorWhenAbsent() {
        DemoEntity entity = new DemoEntity();

        handler(null).insertFill(metaObject(entity));

        assertThat(entity.getCreatedBy()).isNull();
        assertThat(entity.getCreatedAt()).isNotNull();
    }

    private MetaObject metaObject(Object target) {
        return SystemMetaObject.forObject(target);
    }

    /**
     * 用固定时钟 + 指定审计主体构造被测 handler。
     */
    private LxMetaObjectHandler handler(String auditor) {
        return new LxMetaObjectHandler(FIXED_CLOCK, () -> auditor);
    }

    static class DemoEntity {

        private String createdBy;

        private OffsetDateTime createdAt;

        private String updatedBy;

        private OffsetDateTime updatedAt;

        private String delFlag;

        public String getCreatedBy() {
            return createdBy;
        }

        public void setCreatedBy(String createdBy) {
            this.createdBy = createdBy;
        }

        public OffsetDateTime getCreatedAt() {
            return createdAt;
        }

        public void setCreatedAt(OffsetDateTime createdAt) {
            this.createdAt = createdAt;
        }

        public String getUpdatedBy() {
            return updatedBy;
        }

        public void setUpdatedBy(String updatedBy) {
            this.updatedBy = updatedBy;
        }

        public OffsetDateTime getUpdatedAt() {
            return updatedAt;
        }

        public void setUpdatedAt(OffsetDateTime updatedAt) {
            this.updatedAt = updatedAt;
        }

        public String getDelFlag() {
            return delFlag;
        }

        public void setDelFlag(String delFlag) {
            this.delFlag = delFlag;
        }
    }
}
