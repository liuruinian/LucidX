package com.lucidx.ai.app.service.impl;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.lucidx.ai.app.service.KnowledgeBaseResult;
import com.lucidx.ai.app.service.KnowledgeQueryService;
import com.lucidx.ai.app.service.KnowledgeSearchResult;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class KnowledgeQueryServiceImpl implements KnowledgeQueryService {
	private final JdbcTemplate jdbcTemplate;

	public KnowledgeQueryServiceImpl(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Override
	@Transactional(readOnly = true)
	public List<KnowledgeBaseResult> listBases(Long tenantId) {
		return this.jdbcTemplate.query("""
			SELECT id, tenant_id, name, collection_name, enabled
			FROM lx_ai_knowledge_base WHERE tenant_id = ? ORDER BY name, id
			""", (result, rowNumber) -> new KnowledgeBaseResult(result.getObject("id", UUID.class),
				result.getLong("tenant_id"), result.getString("name"), result.getString("collection_name"),
				result.getBoolean("enabled")), tenantId);
	}

	@Override
	@Transactional(readOnly = true)
	public List<KnowledgeSearchResult> search(Long tenantId, UUID baseId, String query, int limit) {
		if (query == null || query.isBlank() || limit < 1 || limit > 50) {
			throw new IllegalArgumentException("检索参数不合法");
		}
		List<String> terms = List.of(query.toLowerCase(Locale.ROOT).split("\\s+"));
		List<KnowledgeSearchResult> matches = new ArrayList<>();
		this.jdbcTemplate.query("""
			SELECT c.document_id, c.chunk_index, c.text_content
			FROM lx_ai_document_chunk c
			JOIN lx_ai_knowledge_document d ON d.tenant_id = c.tenant_id AND d.id = c.document_id
			WHERE c.tenant_id = ? AND d.knowledge_base_id = ? AND d.status = 'READY'
			""", result -> {
				String text = result.getString("text_content");
				String lower = text.toLowerCase(Locale.ROOT);
				long hits = terms.stream().filter(lower::contains).count();
				if (hits > 0) {
					matches.add(new KnowledgeSearchResult(result.getObject("document_id", UUID.class),
						result.getInt("chunk_index"), (double) hits / terms.size(), text));
				}
			}, tenantId, baseId);
		return matches.stream().sorted(Comparator.comparingDouble(KnowledgeSearchResult::score).reversed())
			.limit(limit).toList();
	}
}
