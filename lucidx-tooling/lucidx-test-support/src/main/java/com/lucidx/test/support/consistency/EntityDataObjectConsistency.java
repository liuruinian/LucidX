package com.lucidx.test.support.consistency;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Entity 与 DataObject 字段类型一致性校验。
 *
 * <p>为什么必须校验：两者靠 {@code BeanUtils.copyProperties} 互转，同名但类型不同（{@code Integer} vs
 * {@code int}、{@code Long} vs {@code Integer}）时 Spring 会**静默跳过**，值就这么丢了，
 * 而且编译期、单测、日志全都看不出来。</p>
 *
 * <p>生成器按同一张类型映射表产出两边，这里作为兜底：生成器模板被改坏时立刻红。</p>
 */
public final class EntityDataObjectConsistency {

    private EntityDataObjectConsistency() {
    }

    /**
     * 同名字段类型必须完全一致（{@code int} 与 {@code Integer} 视为不同）。
     *
     * @throws AssertionError 存在同名字段类型不一致
     */
    public static void assertConsistent(Class<?> entityType, Class<?> dataObjectType) {
        List<String> problems = compare(entityType, dataObjectType);
        if (!problems.isEmpty()) {
            throw new AssertionError(("Entity/DataObject 字段类型不一致：%s <-> %s%n%s")
                    .formatted(entityType.getName(), dataObjectType.getName(), String.join(System.lineSeparator(), problems)));
        }
    }

    /**
     * 在 {@link #assertConsistent} 之上，额外要求 DataObject 覆盖 Entity 的全部实例字段。
     */
    public static void assertConsistentAndComplete(Class<?> entityType, Class<?> dataObjectType) {
        List<String> problems = compare(entityType, dataObjectType);
        Map<String, Class<?>> entityFields = instanceFieldTypes(entityType);
        Map<String, Class<?>> dataObjectFields = instanceFieldTypes(dataObjectType);
        entityFields.keySet().stream()
                .filter(name -> !dataObjectFields.containsKey(name))
                .forEach(name -> problems.add("DataObject 缺少字段: " + name));
        if (!problems.isEmpty()) {
            throw new AssertionError(("Entity/DataObject 不一致：%s <-> %s%n%s")
                    .formatted(entityType.getName(), dataObjectType.getName(), String.join(System.lineSeparator(), problems)));
        }
    }

    /**
     * 返回问题清单，空表示一致；便于上层自定义输出格式。
     */
    public static List<String> compare(Class<?> entityType, Class<?> dataObjectType) {
        Map<String, Class<?>> entityFields = instanceFieldTypes(entityType);
        Map<String, Class<?>> dataObjectFields = instanceFieldTypes(dataObjectType);
        List<String> problems = new ArrayList<>();
        entityFields.forEach((name, entityFieldType) -> {
            Class<?> dataObjectFieldType = dataObjectFields.get(name);
            if (dataObjectFieldType != null && !dataObjectFieldType.equals(entityFieldType)) {
                problems.add("字段 %s: entity=%s, dataObject=%s".formatted(
                        name, entityFieldType.getSimpleName(), dataObjectFieldType.getSimpleName()));
            }
        });
        return problems;
    }

    /**
     * 收集实例字段（含父类），跳过静态与合成字段。
     */
    public static Map<String, Class<?>> instanceFieldTypes(Class<?> type) {
        Map<String, Class<?>> result = new LinkedHashMap<>();
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (field.isSynthetic() || Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                result.putIfAbsent(field.getName(), field.getType());
            }
        }
        return result;
    }
}
