package com.lucidx.codegen;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.lang.model.SourceVersion;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;

record Manifest(
    int schemaVersion,
    String service,
    String packageName,
    boolean standalone,
    String domain,
    String entity,
    String label,
    String table,
    String tenantMode,
    List<String> owners,
    boolean dataScope,
    boolean audit,
    int migrationVersion,
    List<Integer> resourceIds,
    List<String> actions,
    String route,
    String component,
    List<Field> fields
) {
    private static final int MAX_BYTES = 1_048_576;

    private static final Set<String> RESERVED = Set.of(
        "id", "tenant_id", "owner_user_id", "owner_dept_id", "owner_org_id", "created_at", "updated_at", "created_by",
        "updated_by", "del_flag", "version", "wait", "notify", "notify_all", "hash_code", "to_string", "get_class",
        "clone", "finalize", "equals", "record", "yield", "sealed", "permits", "var", "constructor", "prototype",
        "string", "integer", "boolean", "long", "object", "list", "map", "set", "optional", "page_result",
        "provided", "submitted", "field_access", "system", "auth", "gateway", "bff", "common", "api", "test", "field_policy",
        "con", "prn", "aux", "nul", "password", "secret", "token", "access_token", "refresh_token"
    );

    private static final ObjectMapper JACKSON = new ObjectMapper(JsonFactory.builder()
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .streamReadConstraints(StreamReadConstraints.builder()
            .maxNestingDepth(32)
            .maxNumberLength(12)
            .maxStringLength(2048)
            .build())
        .build())
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT);

    private static final Schema SCHEMA = loadSchema();

    static Manifest read(Path path) throws IOException {
        if (!Files.isRegularFile(path)) {
            throw new IllegalArgumentException("需要一个 JSON 清单文件");
        }
        try (var stream = Files.newInputStream(path)) {
            byte[] bytes = stream.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                throw new IllegalArgumentException("清单不能超过 1 MiB");
            }
            var json = JACKSON.readTree(bytes);
            var violations = SCHEMA.validate(json);
            if (!violations.isEmpty()) {
                var first = violations.getFirst();
                throw new IllegalArgumentException("清单不满足 v1 · " + first.getInstanceLocation() + " " + first.getKeyword());
            }
            Manifest manifest = JACKSON.treeToValue(json, Manifest.class);
            manifest.validate();
            return manifest;
        } catch (JsonProcessingException failure) {
            throw new IllegalArgumentException("清单不是符合要求的单个 JSON 文档", failure);
        }
    }

    private static Schema loadSchema() {
        try (var source = Manifest.class.getResourceAsStream("/schema/v1.json")) {
            return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                .getSchema(source);
        } catch (IOException failure) {
            throw new IllegalStateException("内置清单格式不可用", failure);
        }
    }

    private static void requireIdentifier(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (SourceVersion.isKeyword(name) || RESERVED.contains(snakeCase(name)) || SqlReservations.isKeyword(lower)
            || name.endsWith("Provided") || lower.matches("(lpt|com)[0-9]") || !name.matches("[a-z][a-zA-Z0-9]*")) {
            throw new IllegalArgumentException("字段或业务域与保留名称冲突 · " + name);
        }
    }

    private static String snakeCase(String name) {
        return name.replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT);
    }

    String prefix() {
        return service + ":" + domain;
    }

    String migration() {
        return "lucidx-deploy/sql/migration/V" + migrationVersion + "__" + table.substring(3) + ".sql";
    }

    String seed() {
        return "lucidx-deploy/sql/seed/R__" + table.substring(3) + "_resource_seed.sql";
    }

    int firstId() {
        return resourceIds.getFirst();
    }

    int lastId() {
        return resourceIds.getLast();
    }

    String marker() {
        return "lucidx-codegen:v1 " + prefix();
    }

    private void validate() {
        requireIdentifier(domain);
        if (!packageName.equals("com.lucidx." + service) || !service.equals(standalone ? domain : "system")) {
            throw new IllegalArgumentException("服务与包名必须匹配，独立服务名必须等于业务域");
        }
        if (!entity.equalsIgnoreCase(domain) || !table.endsWith("_" + domain) || table.startsWith("lx_sys_")) {
            throw new IllegalArgumentException("实体与表名必须匹配业务域，禁止使用系统表前缀");
        }
        if (!route.equals("/" + service + "/" + domain) || !component.equals(route.substring(1) + "/index")) {
            throw new IllegalArgumentException("路由、组件和服务路径不一致");
        }
        Field key = fields.getFirst();
        if (!key.name.equals("code") || !key.type.equals("STRING") || key.sensitive != null) {
            throw new IllegalArgumentException("首列必须为非敏感字符串 code，租户内唯一");
        }
        Set<String> columns = new HashSet<>();
        for (Field field : fields) {
            requireIdentifier(field.name);
            if (!columns.add(field.column()) || field.label.contains("\n")) {
                throw new IllegalArgumentException("字段重复或标签非法 · " + field.name);
            }
        }
        long required = 9 + 3 * fields.stream()
            .filter(field -> field.sensitive != null)
            .count();
        if (lastId() - firstId() + 1 < required) {
            throw new IllegalArgumentException("资源 ID 区间过小，至少需要 " + required);
        }
    }

    record Field(
        String name,
        String type,
        String label,
        Integer length,
        String sensitive
    ) {
        String column() {
            return snakeCase(name);
        }
    }
}
