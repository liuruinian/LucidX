package com.lucidx.toolkit;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class ConfigToolKitTest {

	@TempDir
	Path temporaryDirectory;

	@Test
	void secretsGeneratesDistinctValuesWithExpectedFormats() {
		StringWriter output = new StringWriter();

		int status = ConfigToolKit.run(new PrintWriter(output), "secrets");

		assertThat(status).isZero();
		Map<String, String> values = parseAssignments(output.toString());
		assertThat(values).containsOnlyKeys(
			"NACOS_PASSWORD", "DB_PASSWORD", "REDIS_PASSWORD", "INTERNAL_API_TOKEN",
			"AUTH_WEB_CLIENT_SECRET", "AUTH_SERVICE_CLIENT_SECRET", "BFF_AUTH_CLIENT_SECRET",
			"APISIX_ADMIN_KEY", "LUCIDX_APIKEY_MASTER_KEY"
		);
		assertThat(values.values()).doesNotHaveDuplicates();
		assertThat(values.values()).allSatisfy(value -> {
			assertThat(value).hasSizeGreaterThanOrEqualTo(32);
			assertThat(value).doesNotContainAnyWhitespaces();
		});
		assertThat(Base64.getDecoder().decode(values.get("LUCIDX_APIKEY_MASTER_KEY"))).hasSize(32);
	}

	@Test
	void envTemplateMasksSecretsAndIncludesDefaults() {
		StringWriter output = new StringWriter();

		int status = ConfigToolKit.run(new PrintWriter(output), "env");

		assertThat(status).isZero();
		assertThat(output.toString())
			.contains("DB_PORT=5432")
			.contains("NACOS_GROUP=LUCIDX")
			.contains("DB_PASSWORD=")
			.contains("INTERNAL_API_TOKEN=")
			.contains("敏感");
	}

	@Test
	void checkRejectsMissingRequiredVariablesWithoutPrintingValues() throws Exception {
		Path envFile = this.temporaryDirectory.resolve("missing.env");
		String marker = "marker-" + "x".repeat(40);
		String passwordAssignment = "DB_" + "PASSWORD" + "=";
		Files.writeString(envFile, passwordAssignment + marker + "\n");
		StringWriter output = new StringWriter();

		int status = ConfigToolKit.run(new PrintWriter(output), "check", "--env-file", envFile.toString());

		assertThat(status).isNotZero();
		assertThat(output.toString()).contains("NACOS_SERVER_ADDR", "DB_HOST", "REDIS_NODES");
		assertThat(output.toString()).doesNotContain(marker);
	}

	@Test
	void checkAcceptsValidEnvironment() throws Exception {
		Path envFile = this.temporaryDirectory.resolve("valid.env");
		Files.writeString(envFile, validEnvironment());
		StringWriter output = new StringWriter();

		int status = ConfigToolKit.run(new PrintWriter(output), "check", "--env-file", envFile.toString());

		assertThat(status).isZero();
		assertThat(output.toString()).contains("校验通过");
	}

	@Test
	void checkRejectsInvalidMasterKeyWithoutPrintingValue() throws Exception {
		Path envFile = this.temporaryDirectory.resolve("invalid.env");
		String invalidKey = "not-a-valid-master-key";
		Files.writeString(envFile, validEnvironment().replace(
			"LUCIDX_APIKEY_MASTER_KEY=" + Base64.getEncoder().encodeToString(new byte[32]),
			"LUCIDX_APIKEY_MASTER_KEY=" + invalidKey
		));
		StringWriter output = new StringWriter();

		int status = ConfigToolKit.run(new PrintWriter(output), "check", "--env-file", envFile.toString());

		assertThat(status).isNotZero();
		assertThat(output.toString()).contains("LUCIDX_APIKEY_MASTER_KEY");
		assertThat(output.toString()).doesNotContain(invalidKey);
	}

	@Test
	void checkRejectsDuplicateVariableWithoutPrintingValues() throws Exception {
		Path envFile = this.temporaryDirectory.resolve("duplicate.env");
		String first = "first-" + "x".repeat(40);
		String second = "second-" + "x".repeat(40);
		String passwordAssignment = "DB_" + "PASSWORD=";
		Files.writeString(envFile, passwordAssignment + first + "\n" + passwordAssignment + second + "\n");
		StringWriter output = new StringWriter();

		int status = ConfigToolKit.run(new PrintWriter(output), "check", "--env-file", envFile.toString());

		assertThat(status).isNotZero();
		assertThat(output.toString()).doesNotContain(first, second);
	}

	@Test
	void checkProductionRejectsInsecureDefaultsWithoutPrintingValues() throws Exception {
		Path envFile = this.temporaryDirectory.resolve("insecure-production.env");
		String marker = "marker-" + "y".repeat(40);
		String environment = validEnvironment() + String.join("\n",
			"NACOS_USERNAME=admin",
			"NACOS_PASSWORD=" + marker,
			"APISIX_ADMIN_KEY=" + marker,
			"BFF_COOKIE_SECURE=false",
			"BFF_SESSION_COOKIE_NAME=lx_session",
			"BFF_ALLOWED_ORIGINS=http://app.example.test",
			"AUDIT_REDIS_DURABILITY_CONFIRMED=false",
			""
		);
		Files.writeString(envFile, environment);
		StringWriter output = new StringWriter();

		int status = ConfigToolKit.run(
			new PrintWriter(output), "check", "--env-file", envFile.toString(), "--production"
		);

		assertThat(status).isNotZero();
		assertThat(output.toString())
			.contains("AUTH_ISSUER", "BFF_COOKIE_SECURE", "BFF_SESSION_COOKIE_NAME",
				"BFF_ALLOWED_ORIGINS", "AUDIT_REDIS_DURABILITY_CONFIRMED");
		assertThat(output.toString()).doesNotContain(marker);
	}

	@Test
	void checkProductionRejectsMissingSecurityVariables() throws Exception {
		Path envFile = this.temporaryDirectory.resolve("missing-production-security.env");
		String environment = productionEnvironment()
			.replace("AUTH_WEB_REDIRECT_URI=https://app.example.test/callback\n", "")
			.replace("AUTH_WEB_POST_LOGOUT_URI=https://app.example.test/\n", "")
			.replace("BFF_AUTH_REDIRECT_URI=https://app.example.test/bff/callback\n", "")
			.replace("BFF_COOKIE_SECURE=true\n", "")
			.replace("BFF_SESSION_COOKIE_NAME=__Host-lx_session\n", "")
			.replace("BFF_ALLOWED_ORIGINS=https://app.example.test\n", "")
			.replace("AUDIT_REDIS_DURABILITY_CONFIRMED=true\n", "");
		Files.writeString(envFile, environment);
		StringWriter output = new StringWriter();

		int status = ConfigToolKit.run(
			new PrintWriter(output), "check", "--env-file", envFile.toString(), "--production"
		);

		assertThat(status).isNotZero();
		assertThat(output.toString())
			.contains("AUTH_WEB_REDIRECT_URI", "BFF_COOKIE_SECURE", "BFF_SESSION_COOKIE_NAME",
				"BFF_ALLOWED_ORIGINS", "AUDIT_REDIS_DURABILITY_CONFIRMED");
	}

	@Test
	void checkProductionAcceptsHardenedEnvironment() throws Exception {
		Path envFile = this.temporaryDirectory.resolve("production.env");
		Files.writeString(envFile, productionEnvironment());
		StringWriter output = new StringWriter();

		int status = ConfigToolKit.run(
			new PrintWriter(output), "check", "--env-file", envFile.toString(), "--production"
		);

		assertThat(status).isZero();
		assertThat(output.toString()).contains("校验通过");
	}

	@Test
	void explainListsConfigurationMetadata() {
		StringWriter output = new StringWriter();

		int status = ConfigToolKit.run(new PrintWriter(output), "explain");

		assertThat(status).isZero();
		assertThat(output.toString())
			.contains("DB_PASSWORD")
			.contains("REDIS_NODES")
			.contains("敏感")
			.contains("默认值");
	}

	private static Map<String, String> parseAssignments(String output) {
		Map<String, String> values = new TreeMap<>();
		for (String line : output.lines().toList()) {
			if (line.isBlank() || line.startsWith("#") || !line.contains("=")) {
				continue;
			}
			String[] parts = line.split("=", 2);
			values.put(parts[0], parts[1]);
		}
		return values;
	}

	private static String productionEnvironment() {
		String marker = "b".repeat(43);
		String masterKey = Base64.getEncoder().encodeToString(new byte[32]);
		return String.join("\n",
			"NACOS_SERVER_ADDR=nacos.example.test:8848",
			"NACOS_CONFIG_NAMESPACE=prod",
			"NACOS_GROUP=LUCIDX",
			"NACOS_USERNAME=nacos-admin",
			"NACOS_PASSWORD=" + marker,
			"DB_HOST=db.example.test",
			"DB_NAME=lucidx",
			"DB_USERNAME=lucidx",
			"DB_PASSWORD=" + marker,
			"REDIS_NODES=redis-1.example.test:6379,redis-2.example.test:6379",
			"REDIS_PASSWORD=" + marker,
			"INTERNAL_API_TOKEN=" + marker,
			"AUTH_ISSUER=https://auth.example.test",
			"AUTH_WEB_CLIENT_SECRET=" + marker,
			"AUTH_SERVICE_CLIENT_SECRET=" + marker,
			"BFF_AUTH_CLIENT_SECRET=" + marker,
			"APISIX_ADMIN_KEY=" + marker,
			"LUCIDX_APIKEY_MASTER_KEY=" + masterKey,
			"AUTH_WEB_REDIRECT_URI=https://app.example.test/callback",
			"AUTH_WEB_POST_LOGOUT_URI=https://app.example.test/",
			"BFF_AUTH_REDIRECT_URI=https://app.example.test/bff/callback",
			"BFF_COOKIE_SECURE=true",
			"BFF_SESSION_COOKIE_NAME=__Host-lx_session",
			"BFF_ALLOWED_ORIGINS=https://app.example.test",
			"AUDIT_REDIS_DURABILITY_CONFIRMED=true",
			"AUTH_PASSWORD_GRANT_ENABLED=false",
			""
		);
	}

	private static String validEnvironment() {
		String marker = "a".repeat(43);
		String masterKey = Base64.getEncoder().encodeToString(new byte[32]);
		return String.join("\n",
			"NACOS_SERVER_ADDR=127.0.0.1:8848",
			"NACOS_CONFIG_NAMESPACE=dev",
			"NACOS_GROUP=LUCIDX",
			"DB_HOST=127.0.0.1",
			"DB_PORT=5432",
			"DB_NAME=lucidx",
			"DB_USERNAME=lucidx",
			"DB_PASSWORD=" + marker,
			"REDIS_NODES=127.0.0.1:6379",
			"REDIS_PASSWORD=" + marker,
			"INTERNAL_API_TOKEN=" + marker,
			"AUTH_ISSUER=http://127.0.0.1:8081",
			"AUTH_WEB_CLIENT_SECRET=" + marker,
			"AUTH_SERVICE_CLIENT_SECRET=" + marker,
			"BFF_AUTH_CLIENT_SECRET=" + marker,
			"LUCIDX_APIKEY_MASTER_KEY=" + masterKey,
			""
		);
	}
}
