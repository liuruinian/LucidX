package com.lucidx.test.support.tenant;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 用内存仓库验证三断言模板本身能跑通（不依赖数据库，保证模板不自带缺陷）。
 *
 * <p>真实业务域的实现只需把内存 Map 换成走拦截器的查询。</p>
 */
class TenantIsolationTestSupportTest extends TenantIsolationTestSupport {

	private final Map<Long, Long> ownerByRecordId = new ConcurrentHashMap<>();

	@BeforeEach
	void resetStore() {
		this.ownerByRecordId.clear();
		TenantContextHolder.clear();
	}

	@AfterEach
	void clearContext() {
		TenantContextHolder.clear();
	}

	@Override
	protected void writeAs(LxTenant tenant, long id) {
		TenantContextHolder.runWith(tenant, () -> {
			if (!tenant.allowsWrite()) {
				throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED, "平台全租户视图是只读的");
			}
			this.ownerByRecordId.put(id, tenant.tenantId());
		});
	}

	@Override
	protected long countVisibleAs(LxTenant tenant) {
		return TenantContextHolder.callWith(tenant, () -> this.ownerByRecordId.values().stream()
			.filter(owner -> owner.equals(tenant.tenantId()))
			.count());
	}

	@Override
	protected long countVisiblePlatformWide() {
		return TenantContextHolder.callWith(this.platformWide, () -> (long) this.ownerByRecordId.size());
	}

	@Override
	protected Long tenantIdOf(long id) {
		return this.ownerByRecordId.get(id);
	}

	@Test
	@DisplayName("平台视图下的写操作必须被拒绝（模板的隐含约束）")
	void platformWideWriteShouldBeRejected() {
		assertThatThrownBy(() -> writeAs(this.platformWide, 920_001L))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.CROSS_TENANT_DENIED.getCode());
	}
}
