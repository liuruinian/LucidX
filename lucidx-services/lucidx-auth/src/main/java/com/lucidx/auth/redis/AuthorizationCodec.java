package com.lucidx.auth.redis;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jspecify.annotations.Nullable;

import org.springframework.security.jackson2.SecurityJackson2Modules;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.jackson2.OAuth2AuthorizationServerJackson2Module;

/** 保留 SAS 的安全类型白名单，业务声明和令牌元数据使用显式字段，不接受外部类型名。 */
final class AuthorizationCodec {
	private static final String CLAIMS = "lx_claims";

	private static final TypeReference<Map<String, Object>> ATTRIBUTES = new TypeReference<>() {
	};

	private final ObjectMapper envelope = new ObjectMapper();

	private final ObjectMapper security = new ObjectMapper();

	private final RegisteredClientRepository clients;

	AuthorizationCodec(RegisteredClientRepository clients) {
		this.clients = clients;
		this.security.registerModules(SecurityJackson2Modules.getModules(AuthorizationCodec.class.getClassLoader()));
		this.security.registerModule(new OAuth2AuthorizationServerJackson2Module());
	}

	String encode(OAuth2Authorization authorization, List<OAuth2Authorization.Token<?>> tokens) {
		Map<String, Object> attributes = new LinkedHashMap<>(authorization.getAttributes());
		attributes.remove(RedisOAuth2AuthorizationService.REVISION);
		Object claims = attributes.remove(CLAIMS);

		try {
			Document document = new Document(
				authorization.getId(),
				authorization.getRegisteredClientId(),
				authorization.getPrincipalName(),
				authorization.getAuthorizationGrantType().getValue(),
				authorization.getAuthorizedScopes(),
				this.security.writeValueAsString(attributes),
				claims,
				tokens.stream().map(StoredToken::of).toList()
			);
			return this.envelope.writeValueAsString(document);
		}
		catch (JsonProcessingException failure) {
			throw new IllegalStateException("授权记录序列化失败", failure);
		}
	}

	@Nullable OAuth2Authorization decode(String json) {
		try {
			Document document = this.envelope.readValue(json, Document.class);
			RegisteredClient client = this.clients.findById(document.clientId());
			if (client == null) {
				return null;
			}
			OAuth2Authorization.Builder builder = OAuth2Authorization.withRegisteredClient(client)
				.id(document.id())
				.principalName(document.principal())
				.authorizationGrantType(new AuthorizationGrantType(document.grantType()))
				.authorizedScopes(document.scopes());
			this.security.readValue(document.attributes(), ATTRIBUTES).forEach(builder::attribute);
			if (document.claims() != null) {
				builder.attribute(CLAIMS, document.claims());
			}
			document.tokens().forEach(token -> token.restore(builder));
			return builder.build();
		}
		catch (JsonProcessingException failure) {
			throw new IllegalStateException("授权记录反序列化失败", failure);
		}
	}

	private record Document(
		String id,
		String clientId,
		String principal,
		String grantType,
		Set<String> scopes,
		String attributes,
		@Nullable Object claims,
		List<StoredToken> tokens
	) {
		private Document {
			scopes = Collections.unmodifiableSet(new LinkedHashSet<>(scopes));
			tokens = List.copyOf(tokens);
		}

		@Override
		public String toString() {
			return "Document[redacted]";
		}
	}

	private record StoredToken(
		String kind,
		String value,
		@Nullable Long issued,
		@Nullable Long expires,
		@Nullable String scheme,
		@Nullable Set<String> scopes,
		Map<String, Object> metadata,
		@Nullable Map<String, Object> claims,
		List<String> instantClaims,
		List<String> dateClaims
	) {
		private StoredToken {
			scopes = scopes == null ? null : Collections.unmodifiableSet(new LinkedHashSet<>(scopes));
			metadata = Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
			claims = claims == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(claims));
			instantClaims = List.copyOf(instantClaims);
			dateClaims = List.copyOf(dateClaims);
		}

		static StoredToken of(OAuth2Authorization.Token<?> source) {
			OAuth2Token token = source.getToken();
			Map<String, Object> metadata = new LinkedHashMap<>(source.getMetadata());
			metadata.remove(OAuth2Authorization.Token.CLAIMS_METADATA_NAME);
			Map<String, Object> original = token instanceof OidcIdToken oidc ? oidc.getClaims() : source.getClaims();
			Map<String, Object> claims = original == null ? null : new LinkedHashMap<>(original);
			List<String> instants = new ArrayList<>();
			List<String> dates = new ArrayList<>();
			if (claims != null) {
				claims.replaceAll((name, value) -> {
					if (value instanceof Instant instant) {
						instants.add(name);
						return instant.toEpochMilli();
					}
					if (value instanceof Date date) {
						dates.add(name);
						return date.getTime();
					}
					return value;
				});
			}
			OAuth2AccessToken access = token instanceof OAuth2AccessToken bearer ? bearer : null;
			return new StoredToken(
				AuthorizationCodec.kind(token),
				token.getTokenValue(),
				epoch(token.getIssuedAt()),
				epoch(token.getExpiresAt()),
				access == null ? null : access.getTokenType().getValue(),
				access == null ? null : access.getScopes(),
				metadata,
				claims,
				instants,
				dates
			);
		}

		void restore(OAuth2Authorization.Builder builder) {
			if (!(this.metadata.get(OAuth2Authorization.Token.INVALIDATED_METADATA_NAME) instanceof Boolean)) {
				throw new IllegalStateException("授权记录缺少令牌失效标记");
			}
			Map<String, Object> restoredMetadata = new LinkedHashMap<>(this.metadata);
			Map<String, Object> restoredClaims = this.claims == null ? null : new LinkedHashMap<>(this.claims);
			if (restoredClaims != null) {
				// SAS 读取 nbf 时要求 Instant，刷新 ID Token 时要求 auth_time 保持 Date。
				for (String name : this.instantClaims) {
					restoredClaims.put(name, Instant.ofEpochMilli(((Number) restoredClaims.get(name)).longValue()));
				}
				for (String name : this.dateClaims) {
					restoredClaims.put(name, new Date(((Number) restoredClaims.get(name)).longValue()));
				}
				restoredMetadata.put(OAuth2Authorization.Token.CLAIMS_METADATA_NAME, restoredClaims);
			}
			Instant from = this.issued == null ? null : Instant.ofEpochMilli(this.issued);
			Instant until = this.expires == null ? null : Instant.ofEpochMilli(this.expires);
			OAuth2Token token = switch (this.kind) {
				case "code" -> new OAuth2AuthorizationCode(this.value, from, until);
				case "access_token" -> new OAuth2AccessToken(
					new OAuth2AccessToken.TokenType(this.scheme), this.value, from, until, this.scopes);
				case "refresh_token" -> new OAuth2RefreshToken(this.value, from, until);
				case "id_token" -> new OidcIdToken(this.value, from, until, restoredClaims);
				default -> throw new IllegalStateException("不支持的授权令牌类型");
			};
			builder.token(token, attributes -> attributes.putAll(restoredMetadata));
		}

		private static @Nullable Long epoch(@Nullable Instant instant) {
			return instant == null ? null : instant.toEpochMilli();
		}

		@Override
		public String toString() {
			return "StoredToken[redacted]";
		}
	}

	static String kind(OAuth2Token token) {
		return switch (token) {
			case OAuth2AuthorizationCode ignored -> "code";
			case OAuth2AccessToken ignored -> "access_token";
			case OAuth2RefreshToken ignored -> "refresh_token";
			case OidcIdToken ignored -> "id_token";
			default -> throw new IllegalArgumentException("不支持的授权令牌类型");
		};
	}
}
