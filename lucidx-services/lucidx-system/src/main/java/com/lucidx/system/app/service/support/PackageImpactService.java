package com.lucidx.system.app.service.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.app.vo.ProductPackageImpactVO;
import com.lucidx.system.domain.gateway.ProductPackageGateway;
import com.lucidx.system.domain.gateway.ProductPackageGateway.Impact;
import com.lucidx.system.domain.model.entity.ProductPackage;
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Component;

/** 预览、锁内复核和实际同步共用影响口径，按租户主键顺序分批处理。 */
@Component
public class PackageImpactService {
	private static final int BATCH_SIZE = 128;

	private final ProductPackageGateway packages;

	public PackageImpactService(ProductPackageGateway packages) {
		this.packages = packages;
	}

	/** 资料和显式选择的版本，与数据库时间戳精度无关。版本只用于并发核对。 */
	public static String revision(ProductPackage plan, Set<Long> ids) {
		MessageDigest digest = digest();
		append(digest, plan.getId().toString());
		append(digest, plan.getPackageCode());
		append(digest, plan.getPackageName());
		append(digest, plan.getRemark());
		append(digest, new TreeSet<>(ids).toString());
		return HexFormat.of().formatHex(digest.digest());
	}

	public static void requireRevision(ProductPackage plan, Set<Long> ids, @Nullable String expected) {
		if (expected != null && !revision(plan, ids).equals(expected)) {
			throw new ServiceException(ErrorCode.CONFLICT, "产品包已被其他操作修改，请重新加载后核对");
		}
	}

	public ProductPackageImpactVO preview(@Nullable Long id, Set<Long> original, Set<Long> target) {
		return measure(id, original, target, Mode.PREVIEW);
	}

	public void confirm(long id, Set<Long> original, Set<Long> target, ProductPackageImpactVO expected) {
		if (!expected.equals(measure(id, original, target, Mode.CONFIRM))) {
			throw new ServiceException(ErrorCode.CONFLICT, "绑定企业或授权影响已变化，请重新预览");
		}
	}

	public ProductPackageImpactVO apply(long id, Set<Long> original, Set<Long> target) {
		return measure(id, original, target, Mode.APPLY);
	}

	private ProductPackageImpactVO measure(@Nullable Long id, Set<Long> original, Set<Long> target, Mode mode) {
		ProductPackageImpactVO result = new ProductPackageImpactVO();
		result.setPackageId(id);
		result.setAddedResources(difference(target, original));
		result.setRemovedResources(difference(original, target));
		result.setAddedCount(result.getAddedResources().size());
		result.setRemovedCount(result.getRemovedResources().size());
		result.setTotalResourceCount(target.size());
		result.setChanged(!original.equals(target));
		MessageDigest digest = digest();
		append(digest, new TreeSet<>(target).toString());
		if (id != null && result.isChanged()) {
			long after = 0L;
			while (true) {
				List<Long> ids = this.packages.subscriberBatch(id, after, BATCH_SIZE, mode != Mode.PREVIEW);
				if (ids.isEmpty()) {
					break;
				}
				List<Impact> impacts = this.packages.impacts(id, ids, target);
				if (impacts.size() != ids.size()) {
					throw new ServiceException(ErrorCode.CONFLICT, "绑定企业已变化，请重新预览");
				}
				for (Impact impact : impacts) {
					include(result, impact, digest);
				}
				if (mode == Mode.APPLY) {
					this.packages.synchronize(id, impacts);
				}
				if (ids.size() < BATCH_SIZE) {
					break;
				}
				after = ids.getLast();
			}
		}
		result.setImpactRevision(HexFormat.of().formatHex(digest.digest()));
		return result;
	}

	private static void include(ProductPackageImpactVO result, Impact impact, MessageDigest digest) {
		// 即使绑定数量不变，也要识别目标企业替换、资源回收或会话版本变化。
		append(digest, impact.tenantId().toString());
		append(digest, impact.sessionVersion().toString());
		append(digest, impact.grants().toString());
		append(digest, impact.roles().toString());
		append(digest, Boolean.toString(impact.poolChanged()));
		result.setAffectedTenants(result.getAffectedTenants() + 1);
		result.setRoleGrantsToRevoke(result.getRoleGrantsToRevoke() + impact.grants());
		result.setRolesAffected(result.getRolesAffected() + impact.roles());
		if (impact.invalidatesSession()) {
			result.setSessionInvalidatedTenants(result.getSessionInvalidatedTenants() + 1);
		}
	}

	private static List<Long> difference(Set<Long> left, Set<Long> right) {
		Set<Long> result = new TreeSet<>(left);
		result.removeAll(right);
		return List.copyOf(result);
	}

	private static MessageDigest digest() {
		try {
			return MessageDigest.getInstance("SHA-256");
		}
		catch (NoSuchAlgorithmException failure) {
			throw new IllegalStateException("无法生成变更版本", failure);
		}
	}

	private static void append(MessageDigest digest, String value) {
		digest.update(value.getBytes(StandardCharsets.UTF_8));
		digest.update((byte) 0);
	}

	private enum Mode {
		PREVIEW, CONFIRM, APPLY
	}
}
