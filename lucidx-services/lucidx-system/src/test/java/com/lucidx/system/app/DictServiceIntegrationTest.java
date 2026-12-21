package com.lucidx.system.app;

import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.DictItemCreateCmd;
import com.lucidx.system.app.dto.DictItemUpdateCmd;
import com.lucidx.system.app.dto.DictPageQuery;
import com.lucidx.system.app.dto.DictTypeCreateCmd;
import com.lucidx.system.app.service.DictImportService;
import com.lucidx.system.app.service.DictItemCommandService;
import com.lucidx.system.app.service.DictItemQueryService;
import com.lucidx.system.app.service.DictTypeCommandService;
import com.lucidx.system.app.service.DictTypeQueryService;
import com.lucidx.system.app.service.support.DictCsvCodec;
import com.lucidx.system.app.vo.DictImportResultVO;
import com.lucidx.system.app.vo.DictItemVO;
import com.lucidx.system.app.vo.DictTypeVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 字典域端到端验收：真实 PostgreSQL + 真实 MyBatis-Plus 拦截器链。
 */
@DisplayName("字典域端到端")
class DictServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

	private final DictTypeCommandService dictTypeCommandService;

	private final DictTypeQueryService dictTypeQueryService;

	private final DictItemCommandService dictItemCommandService;

	private final DictItemQueryService dictItemQueryService;

	private final DictImportService dictImportService;

	@Autowired
	DictServiceIntegrationTest(
		JdbcTemplate jdbcTemplate,
		DictTypeCommandService dictTypeCommandService,
		DictTypeQueryService dictTypeQueryService,
		DictItemCommandService dictItemCommandService,
		DictItemQueryService dictItemQueryService,
		DictImportService dictImportService
	) {
		super(jdbcTemplate);
		this.dictTypeCommandService = dictTypeCommandService;
		this.dictTypeQueryService = dictTypeQueryService;
		this.dictItemCommandService = dictItemCommandService;
		this.dictItemQueryService = dictItemQueryService;
		this.dictImportService = dictImportService;
	}

	private static DictTypeCreateCmd typeCmd(String code, String name) {
		DictTypeCreateCmd cmd = new DictTypeCreateCmd();
		cmd.setTypeCode(code);
		cmd.setTypeName(name);
		return cmd;
	}

	private static DictItemCreateCmd itemCmd(String typeCode, String label, String value, int sortNo) {
		DictItemCreateCmd cmd = new DictItemCreateCmd();
		cmd.setTypeCode(typeCode);
		cmd.setLabel(label);
		cmd.setValue(value);
		cmd.setSortNo(sortNo);
		return cmd;
	}

	@BeforeEach
	void cleanDictTables() {
		this.jdbcTemplate.execute("truncate table lx_sys_dict_item, lx_sys_dict_type");
		this.jdbcTemplate.update("insert into lx_sys_dict_type(id,type_code,type_name,system_flag,status) "
			+ "values (30001,'tenant_status','租户状态',true,'ACTIVE'),"
			+ "(30002,'data_scope','数据范围',true,'ACTIVE')");
		this.jdbcTemplate.update("insert into lx_sys_dict_item(id,type_code,label,value,sort_no,status) values "
			+ "(31001,'tenant_status','启用','ACTIVE',1,'ACTIVE'),"
			+ "(31002,'tenant_status','停用','DISABLED',2,'ACTIVE'),"
			+ "(31003,'data_scope','本人','SELF',1,'ACTIVE'),"
			+ "(31004,'data_scope','全部','ALL',2,'ACTIVE')");
	}

	@Test
	void exportPersistsAuditWithinTheSameTransaction() {
		String count = "select count(*) from lx_sys_audit_outbox where event_json->>'operation' = 'system:dict:export'";
		long before = this.jdbcTemplate.queryForObject(count, Long.class);
		assertThat(this.dictItemQueryService.listForExport("tenant_status", null, null)).hasSize(2);
		assertThat(this.jdbcTemplate.queryForObject(count, Long.class)).isEqualTo(before + 1);
	}

	@Test
	@DisplayName("创建类型与字典项，树数量、分页筛选与启用项查询正确")
	void createAndQueryShouldWork() {
		long typeId = this.dictTypeCommandService.create(typeCmd("order_status", "订单状态"));
		this.dictItemCommandService.create(itemCmd("order_status", "待支付", "PENDING", 1));
		long paidId = this.dictItemCommandService.create(itemCmd("order_status", "已支付", "PAID", 2));

		List<DictTypeVO> tree = this.dictTypeQueryService.tree(null, null);
		assertThat(tree).anySatisfy(type -> {
			assertThat(type.getId()).isEqualTo(typeId);
			assertThat(type.getItemCount()).isEqualTo(2L);
		});

		DictPageQuery query = new DictPageQuery();
		query.setTypeCode("order_status");
		query.setKeyword("pending");
		PageResult<DictItemVO> page = this.dictItemQueryService.page(query);
		assertThat(page.total()).isEqualTo(1L);
		assertThat(page.records().get(0).getValue()).isEqualTo("PENDING");

		this.dictItemCommandService.changeStatus(List.of(paidId), "DISABLED");
		assertThat(this.dictItemQueryService.items("order_status"))
			.extracting(DictItemVO::getValue)
			.containsExactly("PENDING");
	}

	@Test
	@DisplayName("类型编码与同类型值重复返回 CONFLICT")
	void duplicatesShouldConflict() {
		this.dictTypeCommandService.create(typeCmd("order_status", "订单状态"));
		assertThatThrownBy(() -> this.dictTypeCommandService.create(typeCmd("order_status", "订单状态2")))
			.isInstanceOf(ServiceException.class)
			.extracting(error -> ((ServiceException) error).getCode())
			.isEqualTo(ErrorCode.CONFLICT.getCode());

		this.dictItemCommandService.create(itemCmd("order_status", "待支付", "PENDING", 1));
		assertThatThrownBy(() -> this.dictItemCommandService.create(itemCmd("order_status", "待付款", "PENDING", 2)))
			.isInstanceOf(ServiceException.class)
			.extracting(error -> ((ServiceException) error).getCode())
			.isEqualTo(ErrorCode.CONFLICT.getCode());
	}

	@Test
	@DisplayName("系统内置类型与字典项受保护")
	void systemBuiltinsShouldBeProtected() {
		assertThatThrownBy(() -> this.dictTypeCommandService.delete(30001L))
			.isInstanceOf(ServiceException.class)
			.extracting(error -> ((ServiceException) error).getCode())
			.isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());

		DictItemUpdateCmd update = new DictItemUpdateCmd();
		update.setId(31001L);
		update.setLabel("启用");
		update.setValue("ENABLED");
		update.setSortNo(1);
		update.setStatus("ACTIVE");
		assertThatThrownBy(() -> this.dictItemCommandService.update(update))
			.isInstanceOf(ServiceException.class)
			.extracting(error -> ((ServiceException) error).getCode())
			.isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());

		assertThatThrownBy(() -> this.dictItemCommandService.delete(31001L))
			.isInstanceOf(ServiceException.class)
			.extracting(error -> ((ServiceException) error).getCode())
			.isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());
	}

	@Test
	@DisplayName("自定义类型存在字典项时不可删除")
	void customTypeWithItemsShouldNotBeDeleted() {
		long typeId = this.dictTypeCommandService.create(typeCmd("order_status", "订单状态"));
		long itemId = this.dictItemCommandService.create(itemCmd("order_status", "待支付", "PENDING", 1));

		assertThatThrownBy(() -> this.dictTypeCommandService.delete(typeId))
			.isInstanceOf(ServiceException.class)
			.extracting(error -> ((ServiceException) error).getCode())
			.isEqualTo(ErrorCode.CONFLICT.getCode());

		this.dictItemCommandService.delete(itemId);
		this.dictTypeCommandService.delete(typeId);
		assertThat(this.dictTypeQueryService.tree("order_status", null)).isEmpty();
	}

	@Test
	@DisplayName("CSV 导入、UPSERT 与行级错误报告")
	void csvImportShouldValidateAtomicallyAndSupportUpsert() {
		this.dictTypeCommandService.create(typeCmd("import_status", "导入状态"));
		byte[] csv = DictCsvCodec.render(List.<String[]>of(
			new String[]{"import_status", "待处理", "PENDING", "1", "ACTIVE", "待处理"},
			new String[]{"import_status", "已完成", "DONE", "2", "ACTIVE", "已完成"}));

		DictImportResultVO first = this.dictImportService.importCsv(csv, false);
		assertThat(first.getFailureCount()).isZero();
		assertThat(first.getSuccessCount()).isEqualTo(2);
		assertThat(this.dictItemQueryService.items("import_status")).hasSize(2);

		byte[] upsert = DictCsvCodec.render(List.<String[]>of(
			new String[]{"import_status", "处理中", "PENDING", "3", "ACTIVE", "已更新"}));
		DictImportResultVO second = this.dictImportService.importCsv(upsert, true);
		assertThat(second.getUpdateCount()).isEqualTo(1);
		assertThat(this.dictItemQueryService.items("import_status"))
			.anySatisfy(item -> {
				assertThat(item.getValue()).isEqualTo("PENDING");
				assertThat(item.getLabel()).isEqualTo("处理中");
				assertThat(item.getSortNo()).isEqualTo(3);
			});

		byte[] invalid = DictCsvCodec.render(List.<String[]>of(
			new String[]{"missing_type", "不存在", "NONE", "1", "ACTIVE", ""},
			new String[]{"import_status", "重复", "PENDING", "4", "ACTIVE", ""}));
		DictImportResultVO failed = this.dictImportService.importCsv(invalid, false);
		assertThat(failed.getFailureCount()).isEqualTo(2);
		assertThat(failed.getErrors()).hasSize(2);
		assertThat(this.dictItemQueryService.items("import_status")).hasSize(2);
	}

	@Test
	@DisplayName("批量启停与批量删除生效")
	void batchOperationsShouldWork() {
		this.dictTypeCommandService.create(typeCmd("batch_status", "批量状态"));
		long first = this.dictItemCommandService.create(itemCmd("batch_status", "第一项", "ONE", 1));
		long second = this.dictItemCommandService.create(itemCmd("batch_status", "第二项", "TWO", 2));

		this.dictItemCommandService.changeStatus(List.of(first, second), "DISABLED");
		assertThat(this.dictItemQueryService.items("batch_status")).isEmpty();

		this.dictItemCommandService.batchDelete(List.of(first, second));
		DictPageQuery query = new DictPageQuery();
		query.setTypeCode("batch_status");
		assertThat(this.dictItemQueryService.page(query).total()).isZero();
	}
}
