package com.lucidx.codegen;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class CodegenCliTest {
    @TempDir
    Path root;

    private Path manifest;

    private String original;

    private StringWriter output;

    @BeforeEach
    void createRepository() throws Exception {
        Files.writeString(root.resolve("pom.xml"), "<project/>");
        Files.createDirectories(root.resolve("lucidx-deploy/sql/migration"));
        Files.createDirectories(root.resolve("lucidx-deploy/sql/seed"));
        manifest = root.resolve("spec.json");
        original = Files.readString(Path.of("../../docs/codegen/asset.json"));
        Files.writeString(manifest, original);
    }

    @Test
    void writesOnlyOnExplicitGenerateAndListsManualIntegration() throws Exception {
        assertThat(run("validate")).isZero();
        assertThat(run("plan")).isZero();
        assertThat(output.toString()).contains("A ", "B ", "C ", "Gateway", "Nacos", "Compose", "BOM");
        assertThat(run("generate")).isZero();
        assertThat(run("plan", "--write")).isNotZero();
        assertThat(run("generate", "--update-generated")).isNotZero();
        assertThat(run("check")).isNotZero();
        assertThat(root.resolve("lucidx-fe")).doesNotExist();

        assertThat(run("generate", "--write")).isZero();
        assertThat(run("check")).isZero();
        assertThat(root.resolve("pom.xml")).hasContent("<project/>");
        assertThat(root.resolve("lucidx-fe/src/api/asset.ts")).content().contains("http");
        assertThat(find("AssetController.java")).content().contains("@PreAuthorize");
        assertThat(find("AssetMapper.java")).content().contains("@DataScope");
        assertThat(find("AssetDO.java")).content().doesNotContain("tenantId", "delFlag");
        assertThat(find("V10__demo_asset.sql")).content().contains("owner_user_id", "tenant_id", "UNIQUE");
        assertThat(find("R__demo_asset_resource_seed.sql")).content().doesNotContain("role_resource");
    }

    @Test
    void preservesExtensionsAndMigrationsAndRepairsOnlyOwnedDrift() throws Exception {
        assertThat(run("generate", "--write")).isZero();
        Path owned = find("AssetController.java");
        Path extension = find("AssetRules.java");
        Path migration = find("V10__demo_asset.sql");
        Path seed = find("R__demo_asset_resource_seed.sql");
        String expected = Files.readString(owned);
        for (Path path : List.of(extension, migration, seed)) {
            Files.writeString(path, Files.readString(path) + "\n// hand edited\n");
        }

        var unchanged = Files.getLastModifiedTime(owned);
        assertThat(run("generate", "--write")).isZero();
        assertThat(Files.getLastModifiedTime(owned)).isEqualTo(unchanged);
        assertThat(run("check")).isZero();

        Files.writeString(owned, expected + "// accidental change");
        Files.delete(find("AssetMapper.java"));

        assertThat(run("check")).isNotZero();
        assertThat(run("generate", "--write")).isNotZero();
        assertThat(owned).content().contains("accidental change");
        assertThat(run("generate", "--write", "--update-generated")).isZero();
        assertThat(run("check")).isZero();
        assertThat(Files.readString(owned)).isEqualTo(expected);
        for (Path path : List.of(extension, migration, seed)) {
            assertThat(path).content().contains("hand edited");
        }
    }

    @Test
    void neverClaimsAnExistingHandwrittenFileEvenWithUpdateFlag() throws Exception {
        Path existing = root.resolve("lucidx-fe/src/api/asset.ts");
        Files.createDirectories(existing.getParent());
        Files.writeString(existing, "export const handWritten = true");

        assertThat(run("generate", "--write", "--update-generated")).isNotZero();
        assertThat(existing).hasContent("export const handWritten = true");
        assertThat(root.resolve("lucidx-services")).doesNotExist();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
        ROW | SCHEMA
        owner_org_id | tenant_id
        dataScope | unknown
        "audit": true | "audit": false
        "code" | "id"
        "name": "name" | "name": "code"
        "name": "name" | "name": "class"
        "name": "name" | "name": "ownerUserId"
        "name": "name" | "name": "group"
        "name": "name" | "name": "bad;drop"
        "name": "name" | "name": "code="
        /system/asset | /system/../../escape
        system/asset/index | //outside
        com.lucidx.system | com.lucidx.other
        "update" | "admin:grant"
        100099 | 100001
        100099 | 100010
        "name": "name" | "name": "provided"
        "name": "name" | "name": "emailProvided"
        "name": "name" | "name": "fieldAccess"
        "资产" | "资产\\n"
        "lx_demo_asset" | "lx_demo_asset\\n"
        100000 | 1200
        EMAIL | SCRIPT
        160 | 5
        INTEGER | SQL
        lx_demo_asset | lx_sys_role
        "entity": "Asset" | "entity": "Other"
        "schemaVersion": 1 | "schemaVersion": 1, "schemaVersion": 1
        """)
    void rejectsMalformedContractsBeforeTouchingOutput(String from, String to) throws Exception {
        assertThat(original).contains(from);
        Files.writeString(manifest, original.replace(from, to));

        assertThat(run("validate")).isNotZero();
        assertThat(run("generate", "--write")).isNotZero();
        assertThat(root.resolve("lucidx-services")).doesNotExist();
    }

    @Test
    void rejectsOversizedOrConcatenatedDocumentsAndMissingSpec() throws Exception {
        Files.writeString(manifest, original + "{}");
        assertThat(run("validate")).isNotZero();
        Files.writeString(manifest, " ".repeat(1_048_577) + original);
        assertThat(run("validate")).isNotZero();
        Files.delete(manifest);
        assertThat(run("validate")).isNotZero();
    }

    @Test
    void reservationsIncludeOptionalExtensionDirectoriesBeforeAnythingIsWritten() throws Exception {
        Path sql = root.resolve("lucidx-deploy/sql");
        Path tables = Files.createDirectories(sql.resolve("migration/workflow"));
        Path resources = Files.createDirectories(sql.resolve("seed/workflow"));
        Path migration = tables.resolve("V110000__workflow.sql");
        Path seed = resources.resolve("R__workflow_resource_seed.sql");

        Files.writeString(migration, "CREATE TABLE lx_demo_asset (id BIGINT);");
        assertThat(run("validate")).isNotZero();

        Files.writeString(migration, "CREATE TABLE lx_workflow_design (id BIGINT);");
        Files.writeString(seed, "-- lucidx-resources 100090 110000\n");
        assertThat(run("validate")).isNotZero();

        Files.writeString(seed, "-- lucidx-resources 110000 110099\n");
        assertThat(run("validate")).isZero();
        assertThat(root.resolve("lucidx-fe")).doesNotExist();
    }

    @Test
    void rejectsSqlAndResourceCollisionsBeforeGeneration() throws Exception {
        Path version = root.resolve("lucidx-deploy/sql/migration/V10__other.sql");
        Files.writeString(version, "select 1;");
        assertThat(run("validate")).isNotZero();
        Files.delete(version);

        Path migration = root.resolve("lucidx-deploy/sql/migration/V22__other.sql");
        Files.writeString(migration, "CREATE TABLE IF NOT EXISTS lx_demo_asset(id BIGINT);");
        assertThat(run("validate")).isNotZero();
        Files.delete(migration);

        Path seed = root.resolve("lucidx-deploy/sql/seed/R__other_resource_seed.sql");
        Files.writeString(seed, "VALUES (100090, 1000, 'MENU', 'T', 'system:other:list');");
        assertThat(run("validate")).isNotZero();
        Files.writeString(seed, "VALUES (200000, 1000, 'MENU', 'T', 'system:asset:list');");
        assertThat(run("validate")).isNotZero();
        Files.writeString(seed, "-- lucidx-resources 100050 100250\n");
        assertThat(run("validate")).isNotZero();
        assertThat(root.resolve("lucidx-fe")).doesNotExist();
    }

    @Test
    void supportsOnlyThePublicBusinessKeyWithoutInventingPermissions() throws Exception {
        var json = new ObjectMapper();
        var node = json.readTree(original);
        var fields = (ArrayNode) node.get("fields");
        while (fields.size() > 1) {
            fields.remove(fields.size() - 1);
        }
        json.writeValue(manifest.toFile(), node);

        int result = run("generate", "--write");

        assertThat(result).as(output.toString()).isZero();
        assertThat(find("AssetFields.java")).content().doesNotContain("field:");
        assertThat(find("R__demo_asset_resource_seed.sql")).content().doesNotContain("field:");
    }

    @Test
    void createsStandaloneServiceAndContractWithoutChangingReactor() throws Exception {
        String standalone = original.replace("system", "asset")
            .replace("\"standalone\": false", "\"standalone\": true");
        Files.writeString(manifest, standalone);

        int result = run("generate", "--write");

        assertThat(result).as(output.toString()).isZero();
        assertThat(root.resolve("lucidx-api/lucidx-api-asset/pom.xml")).isRegularFile();
        assertThat(root.resolve("lucidx-services/lucidx-asset/pom.xml")).isRegularFile();
        assertThat(find("AssetApplication.java")).content().contains("SpringApplication");
        assertThat(find("AssetContractTest.java")).content().contains("REMOTE_CALL_FAILED");
        assertThat(find("AssetPoliciesTest.java")).content().contains("ServiceException");
        assertThat(find("RemoteAssetService.java")).content().contains("@FeignClient", "/internal/asset");
        assertThat(find("RemoteAssetServiceFallbackFactory.java")).content().contains("R.fail");
        assertThat(find("AssetPolicies.java")).content().contains("RemoteFieldPolicyService", "RemoteDataScopeService");
        assertThat(find("InternalAssetController.java")).content().contains("HEADER_INTERNAL_TOKEN");
        assertThat(root.resolve("pom.xml")).hasContent("<project/>");
    }

    private int run(String operation, String... flags) {
        output = new StringWriter();
        List<String> args = new ArrayList<>(List.of(operation, "--spec", manifest.toString(), "--root", root.toString()));
        args.addAll(List.of(flags));
        return CodegenCli.run(new PrintWriter(output, true), args.toArray(String[]::new));
    }

    private Path find(String fileName) throws Exception {
        try (var files = Files.walk(root)) {
            return files.filter(path -> path.getFileName().toString().equals(fileName))
                .findFirst()
                .orElseThrow(() -> new AssertionError(fileName + " missing\n" + output));
        }
    }
}
