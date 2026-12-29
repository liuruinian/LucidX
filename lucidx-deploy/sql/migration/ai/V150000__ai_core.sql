CREATE TABLE IF NOT EXISTS lx_ai_supplier (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    base_url VARCHAR(2048) NOT NULL,
    api_key_ciphertext TEXT NOT NULL,
    api_key_suffix VARCHAR(16) NOT NULL,
    headers_ciphertext TEXT,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, name),
    UNIQUE (tenant_id, id)
);

CREATE INDEX IF NOT EXISTS idx_lx_ai_supplier_tenant ON lx_ai_supplier (tenant_id, name);

CREATE TABLE IF NOT EXISTS lx_ai_supplier_model (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    supplier_id UUID NOT NULL,
    model_name VARCHAR(255) NOT NULL,
    model_type VARCHAR(16) NOT NULL CHECK (model_type IN ('CHAT', 'EMBEDDING')),
    context_window INTEGER,
    capabilities JSONB NOT NULL DEFAULT '{}'::jsonb,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, supplier_id, model_name),
    FOREIGN KEY (tenant_id, supplier_id) REFERENCES lx_ai_supplier(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS lx_ai_mcp_server (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    slug VARCHAR(80) NOT NULL,
    transport VARCHAR(16) NOT NULL CHECK (transport IN ('HTTP', 'STDIO')),
    endpoint VARCHAR(2048),
    command VARCHAR(512),
    arguments JSONB NOT NULL DEFAULT '[]'::jsonb,
    env_ciphertext TEXT,
    config_fingerprint CHAR(64) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, slug)
);

CREATE TABLE IF NOT EXISTS lx_ai_skill (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(512),
    locked_skeleton BOOLEAN NOT NULL DEFAULT TRUE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, name),
    UNIQUE (tenant_id, id)
);

CREATE TABLE IF NOT EXISTS lx_ai_skill_file (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    skill_id UUID NOT NULL,
    path VARCHAR(512) NOT NULL,
    object_key VARCHAR(1024) NOT NULL,
    checksum CHAR(64) NOT NULL,
    size_bytes BIGINT NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    UNIQUE (tenant_id, skill_id, path),
    FOREIGN KEY (tenant_id, skill_id) REFERENCES lx_ai_skill(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS lx_ai_knowledge_base (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    embedding_model_id UUID,
    collection_name VARCHAR(255) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, name),
    UNIQUE (tenant_id, collection_name),
    UNIQUE (tenant_id, id)
);

CREATE TABLE IF NOT EXISTS lx_ai_knowledge_document (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    knowledge_base_id UUID NOT NULL,
    file_name VARCHAR(512) NOT NULL,
    object_key VARCHAR(1024) NOT NULL,
    sha256 CHAR(64) NOT NULL,
    content_type VARCHAR(255) NOT NULL,
    size_bytes BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('UPLOADED','PARSING','EMBEDDING','READY','FAILED')),
    error_reason VARCHAR(2048),
    retry_count INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, knowledge_base_id, sha256),
    UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id, knowledge_base_id) REFERENCES lx_ai_knowledge_base(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS lx_ai_document_chunk (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    document_id UUID NOT NULL,
    chunk_index INTEGER NOT NULL,
    text_content TEXT NOT NULL,
    vector_id VARCHAR(255),
    token_count INTEGER,
    UNIQUE (tenant_id, document_id, chunk_index),
    FOREIGN KEY (tenant_id, document_id) REFERENCES lx_ai_knowledge_document(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS lx_ai_agent (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    slug VARCHAR(120) NOT NULL,
    draft_revision INTEGER NOT NULL DEFAULT 0,
    published_revision INTEGER,
    public_uuid UUID,
    memory_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, slug),
    UNIQUE (public_uuid),
    UNIQUE (tenant_id, id)
);

CREATE TABLE IF NOT EXISTS lx_ai_agent_revision (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    agent_id UUID NOT NULL,
    revision INTEGER NOT NULL,
    system_prompt TEXT NOT NULL,
    model_id UUID,
    resource_snapshot JSONB NOT NULL DEFAULT '{}'::jsonb,
    published_at TIMESTAMPTZ,
    UNIQUE (tenant_id, agent_id, revision),
    FOREIGN KEY (tenant_id, agent_id) REFERENCES lx_ai_agent(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS lx_ai_visitor (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    agent_id UUID NOT NULL,
    token_hash CHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, token_hash),
    UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id, agent_id) REFERENCES lx_ai_agent(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS lx_ai_session (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    agent_id UUID NOT NULL,
    visitor_id UUID NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE','COMPLETED','ABORTED','FAILED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id, agent_id) REFERENCES lx_ai_agent(tenant_id, id) ON DELETE CASCADE,
    FOREIGN KEY (tenant_id, visitor_id) REFERENCES lx_ai_visitor(tenant_id, id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_lx_ai_session_owner ON lx_ai_session (tenant_id, visitor_id, updated_at DESC);
