package com.lucidx.codegen;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Only validated scalar values and collections are exposed to the bundled templates.
 */
final class TemplateModel {
    private TemplateModel() {
    }

    static Map<String, Object> of(Manifest spec) {
        var values = new HashMap<String, Object>();
        values.put("service", spec.service());
        values.put("pkg", spec.packageName());
        values.put("fieldPackage", spec.standalone() ? "com.lucidx.api." + spec.domain() : spec.packageName() + ".domain.model.entity");
        values.put("standalone", spec.standalone());
        values.put("entity", spec.entity());
        values.put("domain", spec.domain());
        values.put("targetType", spec.domain().toUpperCase(Locale.ROOT).replaceAll("[0-9]", "_"));
        values.put("variable", lowerFirst(spec.entity()));
        values.put("title", spec.label());
        values.put("table", spec.table());
        values.put("version", spec.migrationVersion());
        values.put("seed", spec.seed().substring(spec.seed().lastIndexOf('/') + 1));
        values.put("migration", spec.migration().substring(spec.migration().lastIndexOf('/') + 1));
        values.put("route", spec.route());
        values.put("component", spec.component());
        values.put("prefix", spec.prefix());
        values.put("marker", spec.marker());
        values.put("startId", spec.firstId());
        values.put("endId", spec.lastId());
        values.put("keyLength", spec.fields().getFirst().length());
        List<Map<String, Object>> fields = spec.fields().stream()
            .map(TemplateModel::field)
            .toList();
        values.put("fields", fields);
        values.put("numbers", fields.stream().anyMatch(field -> field.get("ts").equals("number")));
        values.put("switches", fields.stream().anyMatch(field -> field.get("ts").equals("boolean")));
        values.put("sensitive", fields.stream()
            .filter(field -> field.containsKey("mask"))
            .toList());
        return Map.copyOf(values);
    }

    private static Map<String, Object> field(Manifest.Field field) {
        var values = new HashMap<String, Object>();
        values.put("name", field.name());
        values.put("getter", Character.toUpperCase(field.name().charAt(0)) + field.name().substring(1));
        values.put("column", field.column());
        values.put("label", field.label());
        values.put("type", field.type());
        switch (field.type()) {
            case "STRING" -> {
                values.put("length", field.length());
                values.put("java", "String");
                values.put("ts", "string");
                values.put("sql", "VARCHAR(" + field.length() + ")");
                values.put("sample", "\"A\"");
                if (field.sensitive() != null) {
                    values.put("mask", field.sensitive());
                    values.put("sample", "null");
                }
            }
            case "INTEGER" -> {
                values.put("java", "Integer");
                values.put("ts", "number");
                values.put("sql", "INTEGER");
                values.put("sample", "1");
            }
            case "BOOLEAN" -> {
                values.put("java", "Boolean");
                values.put("ts", "boolean");
                values.put("sql", "BOOLEAN");
                values.put("sample", "true");
            }
            default -> throw new IllegalArgumentException("未知类型");
        }
        return Map.copyOf(values);
    }

    private static String lowerFirst(String entity) {
        return entity.substring(0, 1).toLowerCase(Locale.ROOT) + entity.substring(1);
    }
}
