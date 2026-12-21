package com.lucidx.codegen;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Indexes the repository's versioned migration names, resource tuples and explicit ID reservations.
 */
final class SqlReservations {
    private static final String SQL = "lucidx-deploy/sql/";

    private static final Pattern ID = Pattern.compile(
        "(?i)\\(\\s*(\\d+)\\s*,\\s*(?:NULL|\\d+)\\s*,\\s*'(?:DIR|MENU|BUTTON|API)'"
    );

    private static final Pattern RANGE = Pattern.compile("(?m)^-- lucidx-resources (\\d+) (\\d+)\\s*$");

    private static final Set<String> KEYWORDS = Set.of(("""
        all analyse analyze and any array as asc asymmetric authorization binary both case cast check
        collate collation column concurrently constraint create cross current_catalog current_date
        current_role current_time current_timestamp current_user default deferrable desc distinct do else end
        except false fetch for foreign freeze from full grant group having ilike in initially inner intersect
        into is isnull join lateral leading left like limit localtime localtimestamp natural not notnull null
        offset on only or order outer overlaps placing primary references returning right select session_user similar
        some symmetric table tablesample then to trailing true union unique user using variadic verbose when where
        window with delete insert update xmin xmax cmin cmax ctid tableoid
        """).strip().split("\\s+"));

    private final Repository repository;

    SqlReservations(Repository repository) {
        this.repository = repository;
    }

    static boolean isKeyword(String name) {
        return KEYWORDS.contains(name);
    }

    private static void validateOwner(Manifest spec, String relative, String sql) {
        if (!sql.startsWith("-- " + spec.marker() + "\n")) {
            throw new IllegalArgumentException("已有同名人工迁移或种子 · " + relative);
        }
        String range = "-- lucidx-resources " + spec.firstId() + " " + spec.lastId();
        if (relative.equals(spec.seed()) && !sql.lines().anyMatch(range::equals)) {
            throw new IllegalArgumentException("已有资源区间不匹配 · " + relative);
        }
    }

    private static void checkResources(Manifest spec, String file, String sql) {
        var ids = ID.matcher(sql);
        while (ids.find()) {
            long id = Long.parseLong(ids.group(1));
            if (id >= spec.firstId() && id <= spec.lastId()) {
                throw new IllegalArgumentException("资源 ID 冲突 · " + file);
            }
        }
        var ranges = RANGE.matcher(sql);
        while (ranges.find()) {
            if (Long.parseLong(ranges.group(1)) <= spec.lastId() && Long.parseLong(ranges.group(2)) >= spec.firstId()) {
                throw new IllegalArgumentException("资源区间冲突 · " + file);
            }
        }
        if (sql.contains("'" + spec.prefix() + ":") || sql.contains("'" + spec.route() + "'")) {
            throw new IllegalArgumentException("权限码或路由已存在 · " + file);
        }
    }

    void validate(Manifest spec) throws IOException {
        Pattern version = Pattern.compile("(?i)^V0*" + spec.migrationVersion() + "(?:[._]0+)*__.+\\.sql$");
        Pattern table = Pattern.compile("(?i)\\bcreate\\s+table\\s+(?:if\\s+not\\s+exists\\s+)?"
            + "(?:\\w+\\.)?\"?" + Pattern.quote(spec.table()) + "\\b");
        var directories = new ArrayDeque<>(List.of(SQL + "migration", SQL + "seed"));
        while (!directories.isEmpty()) {
            String parent = directories.removeFirst();
            Path folder = repository.resolve(parent);
            try (var files = Files.list(folder)) {
                for (Path file : files.sorted().toList()) {
                    String relative = parent + "/" + file.getFileName();
                    // 先校验每一层真实路径，再进入扩展目录，避免跟随联接逃出仓库。
                    if (Files.isDirectory(repository.resolve(relative))) {
                        directories.addLast(relative);
                        continue;
                    }
                    if (!relative.endsWith(".sql")) {
                        continue;
                    }
                    String sql = repository.content(relative);
                    if (relative.equals(spec.migration()) || relative.equals(spec.seed())) {
                        validateOwner(spec, relative, sql);
                        continue;
                    }
                    if (version.matcher(file.getFileName().toString()).matches() || table.matcher(sql).find()) {
                        throw new IllegalArgumentException("迁移版本或表名冲突 · " + relative);
                    }
                    checkResources(spec, relative, sql);
                }
            }
        }
    }
}
