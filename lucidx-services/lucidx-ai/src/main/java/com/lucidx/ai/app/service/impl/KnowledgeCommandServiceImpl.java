package com.lucidx.ai.app.service.impl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

import com.lucidx.ai.app.service.KnowledgeBaseResult;
import com.lucidx.ai.app.service.KnowledgeCommandService;
import com.lucidx.ai.domain.knowledge.DocumentChunker;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class KnowledgeCommandServiceImpl implements KnowledgeCommandService {
	private final JdbcTemplate jdbcTemplate;

	public KnowledgeCommandServiceImpl(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Override
	@Transactional
	public KnowledgeBaseResult createBase(Long tenantId, String name) {
		if (name == null || name.isBlank() || name.length() > 120) {
			throw new IllegalArgumentException("知识库名称不合法");
		}
		UUID id = UUID.randomUUID();
		String collection = "lx_ai_" + tenantId + "_" + id.toString().replace("-", "");
		this.jdbcTemplate.update("""
			INSERT INTO lx_ai_knowledge_base
			(id, tenant_id, name, collection_name, enabled)
			VALUES (?, ?, ?, ?, TRUE)
			""", id, tenantId, name, collection);
		return new KnowledgeBaseResult(id, tenantId, name, collection, true);
	}

	@Override
	@Transactional
	public KnowledgeBaseResult updateBase(Long tenantId, UUID id, String name) {
		if (name == null || name.isBlank() || name.length() > 120) throw new IllegalArgumentException("知识库名称不合法");
		this.jdbcTemplate.update("UPDATE lx_ai_knowledge_base SET name = ?, updated_at = CURRENT_TIMESTAMP "
			+ "WHERE tenant_id = ? AND id = ?", name, tenantId, id);
		return this.jdbcTemplate.queryForObject("SELECT id, tenant_id, name, collection_name, enabled "
			+ "FROM lx_ai_knowledge_base WHERE tenant_id = ? AND id = ?", (result, rowNumber) ->
			new KnowledgeBaseResult(result.getObject("id", UUID.class), result.getLong("tenant_id"),
				result.getString("name"), result.getString("collection_name"), result.getBoolean("enabled")), tenantId, id);
	}

	@Override
	@Transactional
	public void deleteBase(Long tenantId, UUID id) {
		this.jdbcTemplate.update("DELETE FROM lx_ai_knowledge_base WHERE tenant_id = ? AND id = ?", tenantId, id);
	}

	@Override
	@Transactional
	public UUID ingestText(Long tenantId, UUID baseId, String fileName, String contentType, String content) {
		if (fileName == null || fileName.isBlank() || content == null || content.isBlank()
				|| content.getBytes(StandardCharsets.UTF_8).length > 4 * 1024 * 1024) {
			throw new IllegalArgumentException("文档内容不合法或超过大小限制");
		}
		if (!"text/plain".equalsIgnoreCase(contentType) && !"text/markdown".equalsIgnoreCase(contentType)) {
			throw new IllegalArgumentException("首版只支持 TXT 和 Markdown");
		}
		Integer baseCount = this.jdbcTemplate.queryForObject("""
			SELECT COUNT(*) FROM lx_ai_knowledge_base WHERE tenant_id = ? AND id = ? AND enabled = TRUE
			""", Integer.class, tenantId, baseId);
		if (baseCount == null || baseCount != 1) {
			throw new IllegalArgumentException("知识库不存在");
		}
		UUID documentId = UUID.randomUUID();
		String sha256 = sha256(content);
		this.jdbcTemplate.update("""
			INSERT INTO lx_ai_knowledge_document
			(id, tenant_id, knowledge_base_id, file_name, object_key, sha256, content_type,
			 size_bytes, status)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PARSING')
			""", documentId, tenantId, baseId, fileName, "ai/" + tenantId + "/" + documentId,
			sha256, contentType, content.getBytes(StandardCharsets.UTF_8).length);
		int index = 0;
		for (String chunk : DocumentChunker.split(content, 1200, 120)) {
			this.jdbcTemplate.update("""
				INSERT INTO lx_ai_document_chunk
				(id, tenant_id, document_id, chunk_index, text_content, token_count)
				VALUES (?, ?, ?, ?, ?, ?)
				""", UUID.randomUUID(), tenantId, documentId, index++, chunk, chunk.length());
		}
		this.jdbcTemplate.update("""
			UPDATE lx_ai_knowledge_document SET status = 'READY', updated_at = CURRENT_TIMESTAMP
			WHERE tenant_id = ? AND id = ?
			""", tenantId, documentId);
		return documentId;
	}

	private static String sha256(String content) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
				.digest(content.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException failure) {
			throw new IllegalStateException("摘要算法不可用", failure);
		}
	}
}
