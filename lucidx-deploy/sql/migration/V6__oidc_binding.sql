-- OIDC 身份映射：绑定租户、受控 issuer 与上游 subject 到本地用户；不建业务外键，避免阻断用户/租户物理删除。
-- 用户删除由 UserGatewayImpl 同事务清理绑定；租户删除已有用户存在保护。
CREATE TABLE lx_sys_oidc_binding
(
  tenant_id  BIGINT                   NOT NULL CHECK (tenant_id > 0),
  issuer     VARCHAR(512) COLLATE "C" NOT NULL CHECK (issuer <> ''),
  subject    VARCHAR(255) COLLATE "C" NOT NULL CHECK (subject <> ''),
  user_id    BIGINT                   NOT NULL CHECK (user_id > 0),
  created_at TIMESTAMPTZ              NOT NULL DEFAULT now(),
  PRIMARY KEY (tenant_id, issuer, subject)
);
CREATE INDEX idx_lx_oidc_binding_user ON lx_sys_oidc_binding (tenant_id, user_id);
COMMENT ON TABLE lx_sys_oidc_binding IS 'OIDC issuer+subject 到本地用户的显式绑定；不按邮箱自动合并';
