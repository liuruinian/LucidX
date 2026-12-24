// lucidx-codegen:v1 system:asset
package com.lucidx.system.app;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.app.dto.AssetPageQuery;
import com.lucidx.system.app.dto.AssetSaveCmd;
import com.lucidx.system.app.service.AssetCommandService;
import com.lucidx.system.app.service.AssetQueryService;
import com.lucidx.system.app.service.PermissionQueryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfSystemProperty(named = "lucidx.testcontainers", matches = "true")
@TestPropertySource(properties = "lucidx.business.asset.enabled=true")
class AssetIntegrationTest extends AbstractPersistenceIntegrationTest {
	private final AssetCommandService commands;

	private final AssetQueryService queries;

	private final PermissionQueryService permissions;

	@Autowired
	AssetIntegrationTest(
		JdbcTemplate jdbcTemplate,
		AssetCommandService commands,
		AssetQueryService queries,
		PermissionQueryService permissions
	) {
		super(jdbcTemplate);
		this.commands = commands;
		this.queries = queries;
		this.permissions = permissions;
	}

	@Test
	void enforcesTenantAndSelfIsolationOnReadsAndWritesWithRealPostgres() throws Exception {
		try (var actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:asset")) {
			try {
				actor.execute(() -> verifyCrud(actor));
			}
			finally {
				this.jdbcTemplate.update("delete from lx_demo_asset where tenant_id in (?, ?)",
						actor.tenant(), actor.otherTenant());
			}
		}
	}

	private void verifyCrud(BusinessActor actor) {
		var command = command();
		long id = this.commands.create(command);
		assertThat(this.queries.detail(id).code()).isEqualTo("A");
		assertThat(this.jdbcTemplate.queryForObject(
			"select owner_user_id from lx_demo_asset where tenant_id = ? and id = ?",
			Long.class, actor.tenant(), id
		)).isEqualTo(actor.user());
		assertThatThrownBy(() -> this.commands.create(command))
			.isInstanceOfSatisfying(ServiceException.class, error ->
					assertThat(error.getCode()).isEqualTo(ErrorCode.CONFLICT.getCode()));

		var page = new AssetPageQuery();
		page.setCode("A");
		assertThat(this.queries.page(page).total()).isEqualTo(1);
		command.setCode("B");
		this.commands.update(id, command);
		assertThat(this.queries.detail(id).code()).isEqualTo("B");
		assertThat(this.queries.page(page).records()).isEmpty();

		this.jdbcTemplate.update("update lx_demo_asset set owner_user_id = ? where id = ?", actor.user() + 1, id);
		assertInaccessible(id, command);
		this.jdbcTemplate.update(
			"update lx_demo_asset set owner_user_id = ?, tenant_id = ? where id = ?",
			actor.user(), actor.otherTenant(), id
		);
		assertInaccessible(id, command);

		long own = this.commands.create(command);
		this.commands.delete(own);
		assertThat(this.queries.page(new AssetPageQuery()).total()).isZero();
		assertThat(this.jdbcTemplate.queryForObject(
				"select count(*) from lx_demo_asset where id = ?", Long.class, id)).isOne();
	}

	private void assertInaccessible(long id, AssetSaveCmd command) {
		assertThat(this.queries.page(new AssetPageQuery()).total()).isZero();
		assertThatThrownBy(() -> this.queries.detail(id)).isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> this.commands.update(id, command)).isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> this.commands.delete(id)).isInstanceOf(ServiceException.class);
	}

	@Test
	void pageHonorsWhitelistedAssetSorting() throws Exception {
		try (var actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:asset")) {
			try {
				actor.execute(() -> {
					var alpha = command();
					alpha.setCode("ALPHA");
					alpha.setName("首位资产");
					this.commands.create(alpha);
					var zulu = command();
					zulu.setCode("ZULU");
					zulu.setName("末位资产");
					this.commands.create(zulu);
					var query = new AssetPageQuery();
					query.setOrderBy("code");
					query.setOrderDirection("ASC");
					assertThat(this.queries.page(query).records())
						.extracting(com.lucidx.system.app.vo.AssetVO::code)
						.containsExactly("ALPHA", "ZULU");
				});
			}
			finally {
				this.jdbcTemplate.update("delete from lx_demo_asset where tenant_id in (?, ?)",
						actor.tenant(), actor.otherTenant());
			}
		}
	}

	@Test
	void sensitiveValuesRequireWritePermissionAndAreMaskedOrHiddenOnRead() throws Exception {
		try (var actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:asset")) {
			try {
				actor.execute(() -> verifyFields(actor));
			}
			finally {
				this.jdbcTemplate.update("delete from lx_demo_asset where tenant_id = ?", actor.tenant());
			}
		}
	}

	private void verifyFields(BusinessActor actor) {
		var command = command();
		String original = "x@y.co";
		command.setEmail(original);
		long id = this.commands.create(command);
		assertThat(this.queries.detail(id).email()).contains("*").isNotEqualTo(original);

		var patch = command();
		this.commands.update(id, patch);
		assertThat(this.jdbcTemplate.queryForObject(
			"select email from lx_demo_asset where id = ?", String.class, id
		)).isEqualTo(original);
		actor.removeFieldGrants();
		assertThat(this.queries.detail(id).email()).isNull();
		patch.setEmail(null);
		assertThatThrownBy(() -> this.commands.update(id, patch))
			.isInstanceOfSatisfying(ServiceException.class, error ->
					assertThat(error.getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
		assertThatThrownBy(() -> this.commands.create(command)).isInstanceOf(ServiceException.class);
	}

	private AssetSaveCmd command() {
		var command = new AssetSaveCmd();
		command.setCode("A");
		command.setName("A");
		command.setQuantity(1);
		command.setEnabled(true);
		return command;
	}
}
