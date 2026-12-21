package com.lucidx.extension;
import java.util.Arrays;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;

import com.lucidx.common.permission.BusinessResources;
import com.lucidx.common.permission.FieldDefinition;

/** 每个扩展只管理自身的迁移历史。永远不把可卸载脚本交给核心 Flyway 扫描。 */
public record ExtensionRegistration(
    String name,
    int migrationVersion,
    long menuId,
    List<FieldDefinition> fields
) implements BusinessResources {
    private static final MigrationVersion MINIMUM_CORE = MigrationVersion.fromVersion("10");

    public ExtensionRegistration {
        if (name == null || !name.matches("[a-z][a-z0-9]{1,23}") || migrationVersion <= 10 || menuId < 100_000) {
            throw new IllegalArgumentException("扩展名称、迁移号或菜单编号不合法");
        }
        fields = List.copyOf(fields);
    }

    @Override
    public String resourceSeed() {
        return "R__" + name + "_resource_seed.sql";
    }

    @Override
    public String prefix() {
        return "system:" + name;
    }

    public ExtensionRegistration install(Flyway core) {
        var current = core.info().current();
        if (current == null || current.getVersion().compareTo(MINIMUM_CORE) < 0 || current.getState().isFailed()) {
            throw new IllegalStateException("扩展需要先完成核心 V10 迁移");
        }
        String location = "db/extensions/" + name + "/";
        if (getClass().getClassLoader().getResource(location + resourceSeed()) == null) {
            throw new IllegalStateException("扩展缺少独立权限种子 " + name);
        }
        // 现有非空 schema 已有核心表。只为新的历史表建立 0 号基线，不跳过任何扩展脚本。
        var migrations = Flyway.configure()
            .dataSource(core.getConfiguration().getDataSource())
            .table("flyway_history_" + name)
            .locations("classpath:" + location)
            .failOnMissingLocations(true)
            .validateMigrationNaming(true)
            .baselineVersion("0")
            .baselineOnMigrate(true)
            .cleanDisabled(true)
            .load();

        boolean hasInitialMigration = Arrays.stream(migrations.info().all())
            .anyMatch(script -> Integer.toString(migrationVersion).equals(String.valueOf(script.getVersion()))
                && script.getPhysicalLocation() != null);
        if (!hasInitialMigration) {
            throw new IllegalStateException("扩展缺少首次迁移 " + name);
        }
        migrations.migrate();
        return this;
    }
}
