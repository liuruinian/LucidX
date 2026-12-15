package com.lucidx.common.orm.handler;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * 审计字段统一填充：{@code created_by / created_at / updated_by / updated_at / del_flag}。
 *
 * <p>为什么用注入的 {@link Clock} 而不是直接 {@code OffsetDateTime.now()}：
 * 时间相关逻辑一旦写死静态调用，测试就只能靠 sleep 或宽松断言，必然 flaky（设计 6.4 红线）。</p>
 *
 * <p>为什么不用 MyBatis-Plus 的 {@code strictInsertFill}：它会去查 {@code TableInfo}，
 * 而 {@code TableInfo} 只有在 Mapper 扫描过后才存在——这使 handler 无法脱离 Spring 单测，
 * 报错信息也是难以理解的 {@code tableInfo is null}。这里自行实现「字段存在 + 类型匹配 + 当前为空」才填。</p>
 */
public class LxMetaObjectHandler implements MetaObjectHandler {

    public static final String FIELD_CREATED_BY = "createdBy";
    public static final String FIELD_CREATED_AT = "createdAt";
    public static final String FIELD_UPDATED_BY = "updatedBy";
    public static final String FIELD_UPDATED_AT = "updatedAt";
    public static final String FIELD_DEL_FLAG = "delFlag";

    private static final String DEL_FLAG_NOT_DELETED = "0";

    private final Clock clock;

    private final LxAuditorProvider auditorProvider;

    public LxMetaObjectHandler(Clock clock, LxAuditorProvider auditorProvider) {
        this.clock = clock;
        this.auditorProvider = auditorProvider;
    }

    @Override
    public void insertFill(MetaObject metaObject) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        auditor().ifPresent(auditor -> {
            fillIfNull(metaObject, FIELD_CREATED_BY, auditor);
            fillIfNull(metaObject, FIELD_UPDATED_BY, auditor);
        });
        fillIfNull(metaObject, FIELD_CREATED_AT, now);
        fillIfNull(metaObject, FIELD_UPDATED_AT, now);
        fillIfNull(metaObject, FIELD_DEL_FLAG, DEL_FLAG_NOT_DELETED);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        auditor().ifPresent(auditor -> fillIfNull(metaObject, FIELD_UPDATED_BY, auditor));
        fillIfNull(metaObject, FIELD_UPDATED_AT, OffsetDateTime.now(clock));
    }

    /**
     * 字段存在、类型匹配且当前为空时才填充；业务方显式赋的值不会被覆盖。
     */
    private void fillIfNull(MetaObject metaObject, String fieldName, Object value) {
        if (!metaObject.hasSetter(fieldName) || !metaObject.hasGetter(fieldName)) {
            return;
        }
        if (!metaObject.getSetterType(fieldName).isInstance(value)) {
            return;
        }
        if (metaObject.getValue(fieldName) != null) {
            return;
        }
        metaObject.setValue(fieldName, value);
    }

    private Optional<String> auditor() {
        String auditor = auditorProvider.currentAuditor();
        return (auditor == null || auditor.isBlank()) ? Optional.empty() : Optional.of(auditor);
    }
}
