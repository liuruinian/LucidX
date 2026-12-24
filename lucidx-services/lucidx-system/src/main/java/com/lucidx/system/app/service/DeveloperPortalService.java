package com.lucidx.system.app.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.DeveloperPortalVerifyCmd;
import com.lucidx.system.app.service.support.ApiKeySecretCipher;
import com.lucidx.system.app.service.support.DeveloperPrincipal;
import com.lucidx.system.app.vo.DeveloperPortalProfileVO;
import com.lucidx.system.app.vo.DeveloperPortalRouteVO;
import com.lucidx.system.app.vo.DeveloperPortalVerifyVO;
import com.lucidx.system.config.ApiKeyProperties;
import com.lucidx.system.config.DeveloperPortalProperties;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.gateway.ApisixGatewayPort;
import com.lucidx.system.domain.gateway.DeveloperPortalReplayGateway;
import com.lucidx.system.domain.gateway.OpenApiRouteGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.entity.OpenApiRoute;
import com.lucidx.system.domain.model.entity.Tenant;
import com.lucidx.system.domain.model.entity.User;
import com.lucidx.system.domain.model.value.GatewayDebugResponse;
import org.jspecify.annotations.Nullable;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriUtils;

/** API-Key 门户用例：认证、档案、授权路由和受控调用验证。 */
@Service
@ConditionalOnProperty(name = "lucidx.developer-portal.enabled", havingValue = "true")
public class DeveloperPortalService {

	private static final String SIGNATURE_PREFIX = "Signature ";

	private static final Set<String> BLOCKED_PREFIXES = Set.of("/internal", "/actuator", "/system");

	private final ApiKeyBindGateway bindings;

	private final OpenApiRouteGateway routes;

	private final TenantGateway tenants;

	private final UserGateway users;

	private final ApiKeySecretCipher cipher;

	private final ApisixGatewayPort gateway;

	private final ApiKeyProperties apiKeyProperties;

	private final DeveloperPortalProperties properties;

	private final Clock clock;

	private final DeveloperPortalReplayGateway replayGateway;

	public DeveloperPortalService(ApiKeyBindGateway bindings, OpenApiRouteGateway routes,
			TenantGateway tenants, UserGateway users, ApiKeySecretCipher cipher,
			ApisixGatewayPort gateway, ApiKeyProperties apiKeyProperties,
			DeveloperPortalProperties properties, DeveloperPortalReplayGateway replayGateway,
			ObjectProvider<Clock> clocks) {
		this.bindings = bindings;
		this.routes = routes;
		this.tenants = tenants;
		this.users = users;
		this.cipher = cipher;
		this.gateway = gateway;
		this.apiKeyProperties = apiKeyProperties;
		this.properties = properties;
		this.clock = clocks.getIfAvailable(Clock::systemUTC);
		this.replayGateway = replayGateway;
	}

	public DeveloperPrincipal authenticate(String appKey, String method, String requestTarget,
			@Nullable String dateHeader, @Nullable String authorization) {
		ApiKeyBind bind = this.bindings.findByAppKey(appKey)
			.orElseThrow(() -> unauthorized());
		if (!bind.activeForAccess()) {
			throw unauthorized();
		}
		Tenant tenant = this.tenants.findById(bind.getTenantId()).orElseThrow(() -> unauthorized());
		if (!tenant.active() || tenant.expired(OffsetDateTime.now(this.clock))) {
			throw unauthorized();
		}
		LxTenant context = LxTenant.of(tenant.getId(), tenant.getTenantCode(), IsolationMode.ROW,
			tenant.getSessionVersion());
		User user = TenantContextHolder.callWith(context, () -> this.users.findById(bind.getUserId())
			.orElseThrow(() -> unauthorized()));
		if (!user.active()) {
			throw unauthorized();
		}

		String secret = this.cipher.decrypt(bind.getSecretKey());
		Signature signature = parseAuthorization(authorization, appKey);
		InstantRange date = parseDate(dateHeader);
		String signingString = appKey + "\n" + method.toUpperCase(Locale.ROOT) + " " + requestTarget
			+ "\ndate: " + dateHeader + "\n";
		byte[] expected = hmac(secret, signingString);
		if (!MessageDigest.isEqual(expected, signature.signature())) {
			throw unauthorized();
		}
		long skewSeconds = Math.abs(java.time.Duration.between(date.value(), OffsetDateTime.now(this.clock))
			.getSeconds());
		if (skewSeconds > this.properties.getMaxClockSkewSeconds()) {
			throw unauthorized();
		}
		String replayKey = AuditJson.hash(appKey + "\n"
			+ Base64.getEncoder().encodeToString(signature.signature()));
		if (!this.replayGateway.claim(replayKey,
			OffsetDateTime.now(this.clock).plusSeconds(this.properties.getReplayTtlSeconds()).toInstant())) {
			throw unauthorized();
		}
		return new DeveloperPrincipal(bind.getId(), context, appKey, user.getId(), user.getUsername(),
			user.getNickname());
	}

	public DeveloperPortalProfileVO profile() {
		DeveloperPrincipal principal = currentPrincipal();
		ApiKeyBind bind = this.bindings.findById(principal.bindId()).orElseThrow(() -> unauthorized());
		return new DeveloperPortalProfileVO(principal.tenant().tenantId(), principal.tenant().tenantCode(),
			principal.appKey(), bind.getCustomerCode(), bind.getCustomerName(), principal.userId(),
			principal.username(), principal.nickname(), bind.getStatus(), bind.getSyncStatus(),
			bind.getLastSyncAt());
	}

	public List<DeveloperPortalRouteVO> routes() {
		return authorizedRoutes().stream()
			.map(route -> new DeveloperPortalRouteVO(route.getRouteKey(), route.getRouteName(),
				route.getModule(), route.getHttpMethod(), route.getUri(), route.isAclEnabled(),
				route.getStatus(), route.getSyncStatus()))
			.toList();
	}

	public DeveloperPortalVerifyVO verify(DeveloperPortalVerifyCmd command) {
		DeveloperPrincipal principal = currentPrincipal();
		OpenApiRoute route = authorizedRoutes().stream()
			.filter(candidate -> candidate.getHttpMethod().equals(command.getMethod().toUpperCase(Locale.ROOT))
				&& candidate.getUri().equals(command.getPath()))
			.findFirst()
			.orElseThrow(() -> new ServiceException(ErrorCode.FORBIDDEN, "API Key 未授权该路由"));
		ApiKeyBind bind = this.bindings.findById(principal.bindId()).orElseThrow(() -> unauthorized());
		String secret = this.cipher.decrypt(bind.getSecretKey());
		String date = ZonedDateTime.now(this.clock).format(DateTimeFormatter.RFC_1123_DATE_TIME);
		String signingString = principal.appKey() + "\n" + command.getMethod().toUpperCase(Locale.ROOT)
			+ " " + command.getPath() + "\ndate: " + date + "\n";
		String authorization = SIGNATURE_PREFIX + "keyId=\"" + principal.appKey()
			+ "\",algorithm=\"hmac-sha256\",headers=\"@request-target date\",signature=\""
			+ Base64.getEncoder().encodeToString(hmac(secret, signingString)) + "\"";
		GatewayDebugResponse response = this.gateway.send(command.getMethod(), command.getPath(),
			Map.of("Date", date, "Authorization", authorization), null);
		String curl = "curl -i -X " + command.getMethod() + " \""
			+ this.apiKeyProperties.gatewayEndpoint() + command.getPath() + "\" \\\n"
			+ "  -H \"Date: " + date + "\" \\\n"
			+ "  -H 'Authorization: " + authorization + "'";
		return new DeveloperPortalVerifyVO(route.getRouteKey(), response.status(), response.elapsedMs(),
			response.headers(), response.body(), curl);
	}

	private List<OpenApiRoute> authorizedRoutes() {
		DeveloperPrincipal principal = currentPrincipal();
		Set<Long> authorized = this.bindings.findAuthorizedRouteIds(principal.bindId()).stream()
			.collect(java.util.stream.Collectors.toSet());
		return this.routes.listActive().stream()
			.filter(route -> authorized.contains(route.getId()))
			.filter(DeveloperPortalService::publicRoute)
			.toList();
	}

	private DeveloperPrincipal currentPrincipal() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !authentication.isAuthenticated()
				|| !(authentication.getPrincipal() instanceof DeveloperPrincipal principal)) {
			throw unauthorized();
		}
		return principal;
	}

	private static boolean publicRoute(OpenApiRoute route) {
		try {
			String path = canonicalPath(route.getUri());
			return BLOCKED_PREFIXES.stream().noneMatch(prefix ->
				path.equals(prefix) || path.startsWith(prefix + "/"));
		}
		catch (IllegalArgumentException invalid) {
			return false;
		}
	}

	private static String canonicalPath(String value) {
		String path = value;
		for (int attempt = 0; attempt < 3; attempt++) {
			String decoded = UriUtils.decode(path, StandardCharsets.UTF_8);
			if (decoded.equals(path)) {
				break;
			}
			path = decoded;
		}
		String normalized = StringUtils.cleanPath(path).toLowerCase(Locale.ROOT);
		if (!normalized.startsWith("/") || normalized.contains("%")) {
			throw new IllegalArgumentException("invalid route path");
		}
		return normalized;
	}

	private static Signature parseAuthorization(@Nullable String value, String appKey) {
		if (value == null || !value.startsWith(SIGNATURE_PREFIX) || value.length() > 2048) {
			throw unauthorized();
		}
		Map<String, String> parameters = new LinkedHashMap<>();
		for (String part : value.substring(SIGNATURE_PREFIX.length()).split(",", -1)) {
			int separator = part.indexOf('=');
			if (separator < 2) {
				throw unauthorized();
			}
			String key = part.substring(0, separator).trim();
			String raw = part.substring(separator + 1).trim();
			if (!raw.startsWith("\"") || !raw.endsWith("\"") || parameters.putIfAbsent(key,
				raw.substring(1, raw.length() - 1)) != null) {
				throw unauthorized();
			}
		}
		if (parameters.size() != 4 || !appKey.equals(parameters.get("keyId"))
				|| !"hmac-sha256".equals(parameters.get("algorithm"))
				|| !"@request-target date".equals(parameters.get("headers"))) {
			throw unauthorized();
		}
		String encoded = parameters.get("signature");
		if (encoded == null || encoded.length() > 64) {
			throw unauthorized();
		}
		try {
			return new Signature(Base64.getDecoder().decode(encoded));
		}
		catch (IllegalArgumentException invalid) {
			throw unauthorized();
		}
	}

	private InstantRange parseDate(@Nullable String value) {
		if (value == null || value.length() > 64) {
			throw unauthorized();
		}
		try {
			return new InstantRange(ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
				.toOffsetDateTime());
		}
		catch (java.time.format.DateTimeParseException invalid) {
			throw unauthorized();
		}
	}

	private static byte[] hmac(String secret, String value) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
		}
		catch (GeneralSecurityException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "API-Key 签名计算失败", failure);
		}
	}

	private static ServiceException unauthorized() {
		return new ServiceException(ErrorCode.UNAUTHORIZED, "API-Key 认证失败");
	}

	private record Signature(byte[] signature) {
	}

	private record InstantRange(OffsetDateTime value) {
	}
}
