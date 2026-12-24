package com.lucidx.system.app.service.impl;

import com.lucidx.system.app.dto.ApiKeyAuthorizeCmd;
import com.lucidx.system.app.dto.ApiKeyBindCmd;
import com.lucidx.system.app.dto.ApiKeyCreateCmd;
import com.lucidx.system.app.dto.ApiKeyStatusCmd;
import com.lucidx.system.app.dto.ApiKeyUpdateCmd;
import com.lucidx.system.app.service.ApiKeyCommandService;
import com.lucidx.system.app.service.ApiKeySyncService;
import com.lucidx.system.app.service.support.ApiKeyGenerator;
import com.lucidx.system.app.service.support.ApiKeySecretCipher;
import com.lucidx.system.app.vo.ApiKeySecretVO;
import com.lucidx.system.app.vo.ApiKeySyncResultVO;
import com.lucidx.system.domain.gateway.ApisixAdminPort;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.value.ApiKeySyncLease;

import org.springframework.stereotype.Service;

/** 调用本地写事务并在提交后同步。仅在凭证写入确认后向调用者展示一次明文。 */
@Service
public class ApiKeyCommandServiceImpl implements ApiKeyCommandService {

	private final ApiKeyChanges changes;

	private final ApiKeySyncService sync;

	private final ApiKeySecretCipher cipher;

	private final ApisixAdminPort admin;

	public ApiKeyCommandServiceImpl(ApiKeyChanges changes, ApiKeySyncService sync,
			ApiKeySecretCipher cipher, ApisixAdminPort admin) {
		this.changes = changes;
		this.sync = sync;
		this.cipher = cipher;
		this.admin = admin;
	}

	@Override
	public ApiKeySecretVO create(ApiKeyCreateCmd cmd) {
		this.admin.preflight();
		String secret = ApiKeyGenerator.generateSecret();
		ApiKeySyncLease lease = this.changes.create(cmd, this.cipher.encrypt(secret));
		return showOnce(this.sync.deliver(lease), secret);
	}

	@Override
	public void update(ApiKeyUpdateCmd cmd) {
		this.changes.update(cmd);
	}

	@Override
	public void delete(long id) {
		this.sync.deliver(this.changes.delete(id));
	}

	@Override
	public void delete(long id, long expectedVersion) {
		this.sync.deliver(this.changes.delete(id, expectedVersion));
	}

	@Override
	public ApiKeySecretVO rotateSecret(long id) {
		String secret = ApiKeyGenerator.generateSecret();
		ApiKeySyncLease lease = this.changes.rotateSecret(id, this.cipher.encrypt(secret));
		return showOnce(this.sync.deliver(lease), secret);
	}

	@Override
	public ApiKeySecretVO rotateSecret(long id, long expectedVersion) {
		String secret = ApiKeyGenerator.generateSecret();
		ApiKeySyncLease lease = this.changes.rotateSecret(id, this.cipher.encrypt(secret), expectedVersion);
		return showOnce(this.sync.deliver(lease), secret);
	}

	@Override
	public void bind(long id, ApiKeyBindCmd cmd) {
		this.sync.deliver(this.changes.bind(id, cmd));
	}

	@Override
	public void unbind(long id) {
		this.sync.deliver(this.changes.unbind(id));
	}

	@Override
	public void unbind(long id, long expectedVersion) {
		this.sync.deliver(this.changes.unbind(id, expectedVersion));
	}

	@Override
	public void changeStatus(long id, ApiKeyStatusCmd cmd) {
		this.sync.deliver(this.changes.changeStatus(id, cmd));
	}

	@Override
	public ApiKeySyncResultVO saveRoutes(long id, ApiKeyAuthorizeCmd cmd) {
		return result(this.sync.deliver(this.changes.saveRoutes(id, cmd)));
	}

	@Override
	public ApiKeySyncResultVO sync(long id) {
		return result(this.sync.deliver(this.changes.resume(id)));
	}

	private static ApiKeySecretVO showOnce(ApiKeyBind bind, String secret) {
		ApiKeySecretVO vo = new ApiKeySecretVO();
		vo.setId(bind.getId());
		vo.setAppKey(bind.getAppKey());
		vo.setSecret(secret);
		vo.setMessage("APISIX 凭证已同步，Secret 仅展示一次，请立即保存");
		return vo;
	}

	private ApiKeySyncResultVO result(ApiKeyBind bind) {
		ApiKeySyncResultVO vo = new ApiKeySyncResultVO();
		vo.setId(bind.getId());
		vo.setAppKey(bind.getAppKey());
		vo.setSyncStatus(bind.getSyncStatus());
		vo.setSyncMessage(bind.getSyncMessage());
		vo.setLastSyncAt(bind.getLastSyncAt());
		vo.setEffectiveRoutes(this.sync.effectiveRouteKeys(bind));
		return vo;
	}

}
