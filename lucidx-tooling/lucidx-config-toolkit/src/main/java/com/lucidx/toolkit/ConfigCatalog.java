package com.lucidx.toolkit;

import java.util.List;

/**
 * LucidX 部署环境变量目录：默认值来自仓库中的 Nacos 模板与环境变量示例。
 */
final class ConfigCatalog {

	enum SecretKind {
		NONE,
		TOKEN,
		MASTER_KEY
	}

	record EnvironmentVariable(
		String name,
		String description,
		String defaultValue,
		boolean required,
		boolean productionRequired,
		boolean sensitive,
		SecretKind secretKind
	) {
	}

	private static final List<EnvironmentVariable> VARIABLES = List.of(
		required("NACOS_SERVER_ADDR", "Nacos 应用连接地址，host:port", "127.0.0.1:8848"),
		required("NACOS_CONFIG_NAMESPACE", "Nacos 配置命名空间 ID", ""),
		variable("NACOS_DISCOVERY_NAMESPACE", "Nacos 发现命名空间 ID，默认沿用配置命名空间", ""),
		variable("NACOS_GROUP", "Nacos 配置与服务发现分组", "LUCIDX"),
		productionRequired("NACOS_USERNAME", "Nacos 管理账号", ""),
		productionSecret("NACOS_PASSWORD", "Nacos 管理密码"),

		required("DB_HOST", "PostgreSQL 主机名或 IP", "127.0.0.1"),
		variable("DB_PORT", "PostgreSQL 端口", "5432"),
		required("DB_NAME", "PostgreSQL 数据库名", "lucidx"),
		required("DB_USERNAME", "PostgreSQL 账号", ""),
		secret("DB_PASSWORD", "PostgreSQL 密码", true),
		variable("DB_SCHEMA", "PostgreSQL schema", "public"),
		variable("DB_POOL_MAX", "单个服务实例最大数据库连接数", "10"),
		variable("DB_POOL_MIN", "单个服务实例最小空闲数据库连接数", "2"),
		variable("DB_CONNECTION_TIMEOUT_MS", "获取数据库连接超时，单位毫秒", "10000"),
		variable("DB_VALIDATION_TIMEOUT_MS", "数据库连接校验超时，单位毫秒", "3000"),
		variable("DB_IDLE_TIMEOUT_MS", "数据库空闲连接回收时间，单位毫秒", "600000"),
		variable("DB_MAX_LIFETIME_MS", "数据库连接最大存活时间，单位毫秒", "1800000"),
		variable("DB_MAX_REPLICAS", "当前服务最大副本数", "1"),
		variable("DB_EXTRA_REPLICAS", "滚动发布期间额外旧副本数", "1"),
		variable("DB_OTHER_CONNECTIONS", "预留给其他服务或管理工具的连接数", "10"),

		required("REDIS_NODES", "Redis Cluster 节点列表，逗号分隔",
			"127.0.0.1:6371,127.0.0.1:6372,127.0.0.1:6373"),
		variable("REDIS_USERNAME", "Redis ACL 账号", ""),
		secret("REDIS_PASSWORD", "Redis 密码", true),
		variable("REDIS_SSL", "是否启用 Redis TLS", "false"),
		variable("REDIS_MAX_REDIRECTS", "Redis Cluster 最大重定向次数", "3"),
		variable("REDIS_TIMEOUT", "Redis 命令超时", "3s"),
		variable("REDIS_CONNECT_TIMEOUT", "Redis 连接超时", "3s"),
		variable("REDIS_POOL_MAX", "Lettuce 最大活跃连接数", "16"),
		variable("REDIS_POOL_MAX_IDLE", "Lettuce 最大空闲连接数", "8"),
		variable("REDIS_POOL_MIN_IDLE", "Lettuce 最小空闲连接数", "1"),
		variable("REDIS_POOL_WAIT", "Lettuce 获取连接等待时间", "3s"),
		variable("REDIS_IO_THREADS", "Redis 网络 I/O 线程数", "4"),
		variable("REDIS_COMPUTATION_THREADS", "Redis 计算线程数", "4"),
		variable("REDIS_QUEUE_CAPACITY", "Redis 异步任务队列容量", "1024"),
		variable("REDIS_RECONNECT_MIN", "Redis 断线重连最小退避时间", "100ms"),
		variable("REDIS_RECONNECT_MAX", "Redis 断线重连最大退避时间", "5s"),

		variable("LX_HTTP_CONNECT_TIMEOUT_MS", "HTTP 建连超时，单位毫秒", "3000"),
		variable("LX_HTTP_RESPONSE_TIMEOUT_MS", "HTTP 响应头等待超时，单位毫秒", "5000"),
		variable("LX_HTTP_STREAM_TIMEOUT_MS", "流式响应数据块间隔超时，单位毫秒", "30000"),
		variable("LX_HTTP_TOTAL_TIMEOUT_MS", "普通 HTTP 调用总超时，单位毫秒", "15000"),
		variable("LX_HTTP_STREAM_TOTAL_TIMEOUT_MS", "流式 HTTP 调用总超时，单位毫秒", "120000"),
		variable("LX_HTTP_ACQUIRE_TIMEOUT_MS", "HTTP 并发许可等待超时，单位毫秒", "500"),
		variable("LX_HTTP_MAX_CONNECTIONS", "每个下游最大连接数", "64"),
		variable("LX_HTTP_MAX_PENDING", "每个下游最大等待队列长度", "32"),
		variable("LX_HTTP_MAX_CONCURRENT", "每个下游最大并发调用数", "48"),
		variable("LX_HTTP_WINDOW_SIZE", "HTTP 熔断统计窗口大小", "40"),
		variable("LX_HTTP_MINIMUM_CALLS", "HTTP 熔断最小请求数", "20"),
		variable("LX_HTTP_FAILURE_RATE", "HTTP 熔断失败率阈值，单位百分比", "50"),
		variable("LX_HTTP_OPEN_SECONDS", "HTTP 熔断打开秒数", "15"),

		secret("INTERNAL_API_TOKEN", "服务间内部调用共享令牌", true),
		required("AUTH_ISSUER", "JWT 签发者地址，生产必须为 HTTPS", "http://127.0.0.1:8081"),
		secret("AUTH_WEB_CLIENT_SECRET", "Auth Web 客户端密钥", true),
		secret("AUTH_SERVICE_CLIENT_SECRET", "Auth Service 客户端密钥", true),
		secret("BFF_AUTH_CLIENT_SECRET", "BFF 保密客户端密钥", true),
		variable("AUTH_PASSWORD_GRANT_ENABLED", "是否启用旧 password grant，生产保持 false", "false"),
		variable("AUTH_WEB_GRANT_TYPES", "Web 客户端授权类型", "authorization_code,refresh_token"),
		variable("AUTH_WEB_REDIRECT_URI", "Web 授权回调地址，生产必须为 HTTPS",
			"http://127.0.0.1:3000/callback"),
		variable("AUTH_WEB_POST_LOGOUT_URI", "Web 登出回调地址，生产必须为 HTTPS",
			"http://127.0.0.1:3000/"),
		variable("BFF_AUTH_REDIRECT_URI", "BFF 授权回调地址，生产必须为 HTTPS",
			"http://localhost:3001/bff/callback"),
		variable("BFF_ENABLED", "是否启用 BFF", "true"),
		variable("BFF_RENEWAL_INTERVAL", "BFF 会话续期间隔", "30s"),
		variable("BFF_COOKIE_SECURE", "会话 Cookie 是否仅通过 HTTPS 发送", "false"),
		variable("BFF_SESSION_COOKIE_NAME", "会话 Cookie 名，生产使用 __Host- 前缀", "lx_session"),
		variable("BFF_ALLOWED_ORIGINS", "BFF 允许的浏览器来源，逗号分隔",
			"http://localhost:3001,http://127.0.0.1:3001,http://localhost:3000,http://127.0.0.1:3000"),
		variable("BFF_TRUSTED_PROXIES", "BFF 可信代理 IP，逗号分隔", ""),
		variable("GATEWAY_TRUSTED_PROXIES", "Gateway 可信代理 IP，逗号分隔", ""),
		variable("AUDIT_REDIS_DURABILITY_CONFIRMED", "是否已确认 Redis 持久化与恢复能力", "false"),

		productionSecret("APISIX_ADMIN_KEY", "APISIX Admin Key"),
		variable("APISIX_ADMIN_URL", "APISIX 管理端点，生产必须为 HTTPS", "http://localhost:9180"),
		variable("APISIX_GATEWAY_URL", "APISIX 数据面端点，生产必须为 HTTPS", "http://localhost:9080"),
		masterKey("LUCIDX_APIKEY_MASTER_KEY", "API-Key AES-256 主密钥，Base64 编码的 32 字节", true)
	);

	private ConfigCatalog() {
	}

	static List<EnvironmentVariable> variables() {
		return VARIABLES;
	}

	static List<String> secretNames() {
		return VARIABLES.stream()
			.filter(EnvironmentVariable::sensitive)
			.map(EnvironmentVariable::name)
			.toList();
	}

	private static EnvironmentVariable variable(String name, String description, String defaultValue) {
		return new EnvironmentVariable(name, description, defaultValue, false, false, false, SecretKind.NONE);
	}

	private static EnvironmentVariable required(String name, String description, String defaultValue) {
		return new EnvironmentVariable(name, description, defaultValue, true, false, false, SecretKind.NONE);
	}

	private static EnvironmentVariable secret(String name, String description, boolean required) {
		return new EnvironmentVariable(name, description, "", required, false, true, SecretKind.TOKEN);
	}

	private static EnvironmentVariable productionSecret(String name, String description) {
		return new EnvironmentVariable(name, description, "", false, true, true, SecretKind.TOKEN);
	}

	private static EnvironmentVariable productionRequired(String name, String description, String defaultValue) {
		return new EnvironmentVariable(name, description, defaultValue, false, true, false, SecretKind.NONE);
	}

	private static EnvironmentVariable masterKey(String name, String description, boolean required) {
		return new EnvironmentVariable(name, description, "", required, false, true, SecretKind.MASTER_KEY);
	}
}
