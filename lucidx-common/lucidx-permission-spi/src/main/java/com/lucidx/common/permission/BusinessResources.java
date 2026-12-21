package com.lucidx.common.permission;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 服务端编译期资源声明。业务域不得扩展其他域的字段权限或复用基础菜单。
 */
public interface BusinessResources {
    static List<FieldDefinition> register(
        List<FieldDefinition> builtIn,
        Collection<? extends BusinessResources> extensions
    ) {
        var definitions = new ArrayList<>(builtIn);
        Set<String> prefixes = new HashSet<>();
        Set<Long> menus = new HashSet<>();
        Set<Integer> migrations = new HashSet<>();
        Set<String> seeds = new HashSet<>();
        Set<String> registered = new HashSet<>();
        for (var field : builtIn) {
            registered.add(field.permissionPrefix());
        }
        for (var extension : extensions) {
            String prefix = extension.prefix();
            if (extension.migrationVersion() < 7 || !migrations.add(extension.migrationVersion())
                || !extension.resourceSeed().matches("R__[a-z0-9_]+_resource_seed\\.sql") || !seeds.add(extension.resourceSeed())) {
                throw new IllegalArgumentException("业务迁移版本或资源种子无效或重复");
            }
            if (extension.menuId() < 100000 || !menus.add(extension.menuId()) || !prefixes.add(prefix)
                || !prefix.matches("[a-z][a-z0-9]{1,23}:[a-z][a-z0-9]{1,23}")) {
                throw new IllegalArgumentException("业务菜单或权限前缀无效或重复");
            }
            for (var field : extension.fields()) {
                validateField(prefix, field, registered);
                definitions.add(field);
            }
        }
        return List.copyOf(definitions);
    }

    private static void validateField(String prefix, FieldDefinition field, Set<String> registered) {
        if (!field.permissionPrefix().equals(prefix + ":field:" + field.name())
            || field.operations().stream().anyMatch(operation -> !operation.startsWith(prefix + ":"))
            || !registered.add(field.permissionPrefix())) {
            throw new IllegalArgumentException("字段权限重复或越过业务域");
        }
    }

    int migrationVersion();

    String resourceSeed();

    long menuId();

    String prefix();

    List<FieldDefinition> fields();
}
