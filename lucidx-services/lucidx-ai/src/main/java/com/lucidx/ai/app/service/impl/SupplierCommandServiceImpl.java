package com.lucidx.ai.app.service.impl;

import java.net.URI;
import java.util.UUID;

import com.lucidx.ai.app.service.SupplierCommandService;
import com.lucidx.ai.app.service.SupplierResult;
import com.lucidx.ai.domain.security.SecretCipher;
import com.lucidx.ai.domain.supplier.Supplier;
import com.lucidx.ai.config.AiProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SupplierCommandServiceImpl implements SupplierCommandService {
	private final JdbcTemplate jdbcTemplate;
	private final String secretsMasterKey;

	public SupplierCommandServiceImpl(JdbcTemplate jdbcTemplate, AiProperties properties) {
		this.jdbcTemplate = jdbcTemplate;
		this.secretsMasterKey = properties.getSecretsMasterKey();
	}

	@Override
	@Transactional
	public SupplierResult create(Long tenantId, String name, String baseUrl, String apiKey) {
		validateUrl(baseUrl);
		String encrypted = SecretCipher.fromBase64Key(this.secretsMasterKey).encrypt(apiKey);
		UUID id = UUID.randomUUID();
		String suffix = apiKey.length() <= 4 ? "****" : "****" + apiKey.substring(apiKey.length() - 4);
		this.jdbcTemplate.update("""
			INSERT INTO lx_ai_supplier (id, tenant_id, name, base_url, api_key_ciphertext, api_key_suffix, enabled)
			VALUES (?, ?, ?, ?, ?, ?, TRUE)
			""", id, tenantId, name, baseUrl, encrypted, suffix);
		return SupplierResult.from(new Supplier(id, tenantId, name, baseUrl, true, suffix));
	}

	@Override
	@Transactional
	public SupplierResult update(Long tenantId, UUID id, String name, String baseUrl, String apiKey) {
		validateUrl(baseUrl);
		if (apiKey == null || apiKey.isBlank()) {
			this.jdbcTemplate.update("UPDATE lx_ai_supplier SET name = ?, base_url = ?, updated_at = CURRENT_TIMESTAMP "
				+ "WHERE tenant_id = ? AND id = ?", name, baseUrl, tenantId, id);
		}
		else {
			String encrypted = SecretCipher.fromBase64Key(this.secretsMasterKey).encrypt(apiKey);
			String suffix = apiKey.length() <= 4 ? "****" : "****" + apiKey.substring(apiKey.length() - 4);
			this.jdbcTemplate.update("UPDATE lx_ai_supplier SET name = ?, base_url = ?, api_key_ciphertext = ?, "
				+ "api_key_suffix = ?, updated_at = CURRENT_TIMESTAMP WHERE tenant_id = ? AND id = ?",
				name, baseUrl, encrypted, suffix, tenantId, id);
		}
		return this.jdbcTemplate.queryForObject("SELECT id, tenant_id, name, base_url, enabled, api_key_suffix "
			+ "FROM lx_ai_supplier WHERE tenant_id = ? AND id = ?", (result, rowNumber) ->
			SupplierResult.from(new Supplier(result.getObject("id", UUID.class), result.getLong("tenant_id"),
				result.getString("name"), result.getString("base_url"), result.getBoolean("enabled"),
				result.getString("api_key_suffix"))), tenantId, id);
	}

	@Override
	@Transactional
	public void delete(Long tenantId, UUID id) {
		this.jdbcTemplate.update("DELETE FROM lx_ai_supplier WHERE tenant_id = ? AND id = ?", tenantId, id);
	}

	private static void validateUrl(String value) {
		URI uri;
		try {
			uri = URI.create(value);
		}
		catch (IllegalArgumentException failure) {
			throw new IllegalArgumentException("供应商地址格式不正确", failure);
		}
		if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
			throw new IllegalArgumentException("供应商地址必须是无凭据的 HTTPS 地址");
		}
	}
}
