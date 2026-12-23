package com.lucidx.system.app;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.common.web.exception.GlobalExceptionHandler;
import com.lucidx.common.web.filter.XssFilter;
import com.lucidx.common.web.property.LxWebProperties;
import com.lucidx.system.adapter.web.DictItemController;
import com.lucidx.system.adapter.web.DictTypeController;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 字典域端到端验收：真实 PostgreSQL + 真实 MyBatis-Plus 拦截器链。
 */
@DisplayName("字典域端到端")
@Import(PolicySnapshotIntegrationTest.SqlMeasurement.class)
class DictServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

	private static final Logger log = LoggerFactory.getLogger(DictServiceIntegrationTest.class);

	private final PolicySnapshotIntegrationTest.Statements statements;

	private final DictTypeCommandService dictTypeCommandService;

	private final DictTypeQueryService dictTypeQueryService;

	private final DictItemCommandService dictItemCommandService;

	private final DictItemQueryService dictItemQueryService;

	private final DictImportService dictImportService;

	private final MockMvc mvc;

	private final PlatformTransactionManager transactions;

	@Autowired
	DictServiceIntegrationTest(
		JdbcTemplate jdbcTemplate,
		DictTypeCommandService dictTypeCommandService,
		DictTypeQueryService dictTypeQueryService,
		DictItemCommandService dictItemCommandService,
		DictItemQueryService dictItemQueryService,
		DictImportService dictImportService,
		PolicySnapshotIntegrationTest.Statements statements,
		PlatformTransactionManager transactions
	) {
		super(jdbcTemplate);
		this.dictTypeCommandService = dictTypeCommandService;
		this.dictTypeQueryService = dictTypeQueryService;
		this.dictItemCommandService = dictItemCommandService;
		this.dictItemQueryService = dictItemQueryService;
		this.dictImportService = dictImportService;
		this.statements = statements;
		this.transactions = transactions;
		this.mvc = MockMvcBuilders.standaloneSetup(
			new DictItemController(dictItemCommandService, dictItemQueryService, dictImportService),
			new DictTypeController(dictTypeCommandService, dictTypeQueryService))
			.setControllerAdvice(new GlobalExceptionHandler())
			.addFilters(new XssFilter(new LxWebProperties.Xss())).build();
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
		TenantContextHolder.set(LxTenant.platformWide(1L, "platform", 0L));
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

	@AfterEach
	void clearIdentity() {
		TenantContextHolder.clear();
	}

	@Test
	void anItemCannotBeInsertedWhileItsTypeIsBeingDeleted() throws Exception {
		long typeId = this.dictTypeCommandService.create(typeCmd("removed_type", "删除中的类型"));
		LxTenant tenant = TenantContextHolder.require();
		try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
			Future<Long> creation = new TransactionTemplate(this.transactions).execute(status -> {
				this.dictTypeCommandService.delete(typeId);
				Future<Long> task = executor.submit(() -> TenantContextHolder.callWith(tenant,
					() -> this.dictItemCommandService.create(itemCmd("removed_type", "新增", "NEW", 1))));
				await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until(() ->
					this.jdbcTemplate.queryForObject("""
						select exists (select 1 from pg_locks
						where not granted and pg_backend_pid() = any(pg_blocking_pids(pid)))
						""", Boolean.class));
				return task;
			});
			assertThatThrownBy(() -> creation.get(10, TimeUnit.SECONDS))
				.hasCauseInstanceOf(ServiceException.class).hasMessageContaining("字典类型不存在");
		}
		assertThat(this.jdbcTemplate.queryForObject("""
			select count(*) from lx_sys_dict_item where type_code = 'removed_type'
			""", Long.class)).isZero();
	}

	@Test
	void laterChunkFailureRollsBackEveryEarlierInsert() {
		this.dictTypeCommandService.create(typeCmd("chunked", "跨批次测试"));
		byte[] content = DictCsvCodec.render(LongStream.rangeClosed(1, 129)
			.mapToObj(number -> new String[]{"chunked", "项目", "KEY_" + number, "1", "ACTIVE", ""}).toList());
		this.jdbcTemplate.execute("""
			alter table lx_sys_dict_item add constraint ck_dict_rollback_probe check (value <> 'KEY_129')
			""");
		try {
			assertThatThrownBy(() -> this.dictImportService.importCsv(content, false, "chunked"))
				.isInstanceOf(DataIntegrityViolationException.class);
			assertThat(this.dictItemQueryService.items("chunked")).isEmpty();
		}
		finally {
			this.jdbcTemplate.execute("alter table lx_sys_dict_item drop constraint ck_dict_rollback_probe");
		}
	}

	@Test
	void sameCodeDifferentTypesAreUpdatedOnlyAsExplicitlyRequested() {
		this.dictTypeCommandService.create(typeCmd("dispatch", "发货"));
		this.dictTypeCommandService.create(typeCmd("refund", "退款"));
		long first = this.dictItemCommandService.create(itemCmd("dispatch", "旧标签", "NEW", 1));
		long second = this.dictItemCommandService.create(itemCmd("refund", "退款", "NEW", 2));
		assertThatThrownBy(() -> this.dictItemCommandService.batchDelete(List.of(first, second)))
			.isInstanceOf(ServiceException.class);
		DictImportResultVO result = this.dictImportService.importCsv(DictCsvCodec.render(List.of(
			new String[]{"dispatch", "待发货", "NEW", "8", "ACTIVE", ""},
			new String[]{"refund", "已退款", "DONE", "2", "DISABLED", "完成"})), true);
		assertThat(result.getSuccessCount()).isOne();
		assertThat(result.getUpdateCount()).isOne();
		assertThat(this.dictItemQueryService.items("dispatch")).extracting(DictItemVO::getLabel)
			.containsExactly("待发货");
		assertThat(this.dictItemQueryService.items("refund")).extracting(DictItemVO::getLabel)
			.containsExactly("退款");
	}

	@Test
	void batchVersionChangePreventsOtherRowsFromBeingDisabled() throws Exception {
		String first = this.dictItemQueryService.detail(31001L).getRevision();
		String second = this.dictItemQueryService.detail(31002L).getRevision();
		this.jdbcTemplate.update("update lx_sys_dict_item set label = ? where id = 31002", "已变更");
		String batch = """
			{"ids":["31001","31002"],"typeCode":"tenant_status","status":"DISABLED",
			"expectedRevisions":{"31001":"%s","31002":"%s"}}
			""".formatted(first, second);
		this.mvc.perform(put("/system/dict/batch/status").contentType(MediaType.APPLICATION_JSON).content(batch))
			.andExpect(jsonPath("$.code").value(ErrorCode.CONFLICT.getCode()));
		assertThat(this.dictItemQueryService.items("tenant_status")).extracting(DictItemVO::getLabel)
			.containsExactly("启用", "已变更");
	}

	@Test
	void typeVersionsIncludeTheNumberOfItemsAndStatusIsIndependent() throws Exception {
		long type = this.dictTypeCommandService.create(typeCmd("pause_type", "待停用"));
		String revision = this.dictTypeQueryService.tree("pause_type", null).getFirst().getRevision();
		long item = this.dictItemCommandService.create(itemCmd("pause_type", "选项", "ONE", 0));
		String body = """
			{"id":"%s","typeName":"业务分类","description":"测试","status":"DISABLED","expectedRevision":"%s"}
			""";
		this.mvc.perform(put("/system/dict/type").contentType(MediaType.APPLICATION_JSON)
			.content(body.formatted(type, revision)))
			.andExpect(jsonPath("$.code").value(ErrorCode.CONFLICT.getCode()));
		String latest = this.dictTypeQueryService.tree("pause_type", null).getFirst().getRevision();
		this.mvc.perform(put("/system/dict/type").contentType(MediaType.APPLICATION_JSON)
			.content(body.formatted(type, latest))).andExpect(jsonPath("$.code").value(0));
		assertThat(this.dictItemQueryService.items("pause_type")).isEmpty();
		assertThat(this.dictItemQueryService.detail(item).getStatus()).isEqualTo("ACTIVE");
	}

	@Test
	void createHonorsDisabledAndMatchesLiteralAmpersands() throws Exception {
		this.mvc.perform(post("/system/dict").contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"typeCode":"tenant_status","label":"A&B","value":"WAIT","status":"DISABLED"}
				""")).andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
		assertThat(this.dictItemQueryService.items("tenant_status")).hasSize(2);
		this.mvc.perform(get("/system/dict/page").param("typeCode", "tenant_status")
			.param("keyword", "A&B").param("status", "DISABLED"))
			.andExpect(jsonPath("$.data.records[0].value").value("WAIT"));
		this.mvc.perform(post("/system/dict").contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"typeCode":"tenant_status","label":"无效","value":"WRONG","status":"OTHER"}
				""")).andExpect(status().isBadRequest());
	}

	@Test
	void exportHonorsSelectedRowsOrRejectsTheEntireScope() throws Exception {
		byte[] csv = this.mvc.perform(get("/system/dict/export").param("typeCode", "tenant_status")
			.param("ids", "31002")).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		assertThat(DictCsvCodec.parse(csv)).extracting(row -> row[2]).containsExactly("DISABLED");
		for (String selection : List.of("31001,31003", "31001,31001", "31001,9999", "", "0")) {
			this.mvc.perform(get("/system/dict/export").param("typeCode", "tenant_status").param("ids", selection))
				.andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));
		}
	}

	@Test
	void importRespectsTheSelectedTypeAndRejectsDisguisedFiles() throws Exception {
		byte[] csv = ("typeCode,label,value,sortNo,status,remark\n"
			+ "tenant_status,等待,WAIT,1,ACTIVE,\ndata_scope,等待,WAIT,2,ACTIVE,").getBytes(StandardCharsets.UTF_8);
		this.mvc.perform(multipart("/system/dict/import")
			.file(new MockMultipartFile("file", "test.csv", "text/csv", csv)).param("typeCode", "tenant_status"))
			.andExpect(jsonPath("$.data.failureCount").value(1))
			.andExpect(jsonPath("$.data.errors[0].rowNumber").value(3));
		this.mvc.perform(multipart("/system/dict/import")
			.file(new MockMultipartFile("file", "test.xlsx", "application/octet-stream", csv)))
			.andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));
		assertThat(this.dictItemQueryService.items("tenant_status")).hasSize(2);
	}

	@Test
	void staleBatchEditAndDeleteCannotOverwriteNewerDictionaryChanges() throws Exception {
		long type = this.dictTypeCommandService.create(typeCmd("mode_ab", "业务状态"));
		long item = this.dictItemCommandService.create(itemCmd("mode_ab", "初始", "A", 1));
		long other = this.dictItemCommandService.create(itemCmd("mode_ab", "其他", "B", 2));
		String stale = "{\"id\":" + item + ",\"label\":\"过时\",\"value\":\"A\",\"expectedRevision\":\"stale\"}";
		this.mvc.perform(put("/system/dict").contentType(MediaType.APPLICATION_JSON).content(stale))
			.andExpect(jsonPath("$.code").value(ErrorCode.CONFLICT.getCode()));
		String batch = """
			{"ids":[%d,%d],"status":"DISABLED","typeCode":"mode_ab","expectedRevisions":{"%d":"stale"}}
			""".formatted(item, other, item);
		this.mvc.perform(put("/system/dict/batch/status").contentType(MediaType.APPLICATION_JSON).content(batch))
			.andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));
		this.mvc.perform(post("/system/dict/batch/delete").contentType(MediaType.APPLICATION_JSON).content(batch))
			.andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));
		this.mvc.perform(delete("/system/dict/{id}", item).param("expectedRevision", "stale"))
			.andExpect(jsonPath("$.code").value(ErrorCode.CONFLICT.getCode()));
		assertThat(this.dictItemQueryService.items("mode_ab")).extracting(DictItemVO::getLabel)
			.containsExactly("初始", "其他");
		this.dictItemCommandService.batchDelete(List.of(item, other));
		this.mvc.perform(delete("/system/dict/type/{id}", type).param("expectedRevision", "stale"))
			.andExpect(jsonPath("$.code").value(ErrorCode.CONFLICT.getCode()));
	}

	@Test
	void enterpriseCanReadButCannotMutateSharedTypesOrItems() {
		TenantContextHolder.set(LxTenant.of(2L, "fixture", IsolationMode.ROW, 0));
		assertThat(this.dictItemQueryService.items("tenant_status")).hasSize(2);
		assertThatThrownBy(() -> this.dictTypeCommandService.create(typeCmd("alien", "企业类型")))
			.isInstanceOf(ServiceException.class).extracting(ex -> ((ServiceException) ex).getCode())
			.isEqualTo(ErrorCode.FORBIDDEN.getCode());
		assertThatThrownBy(() -> this.dictItemCommandService.create(itemCmd("tenant_status", "外部", "OTHER", 1)))
			.isInstanceOf(ServiceException.class).extracting(ex -> ((ServiceException) ex).getCode())
			.isEqualTo(ErrorCode.FORBIDDEN.getCode());
		assertThatThrownBy(() -> this.dictItemCommandService.changeStatus(List.of(31001L), "DISABLED"))
			.isInstanceOf(ServiceException.class).extracting(ex -> ((ServiceException) ex).getCode())
			.isEqualTo(ErrorCode.FORBIDDEN.getCode());
		assertThat(this.dictItemQueryService.items("tenant_status")).hasSize(2);
	}

	@Test
	void importRejectsDelegatedAccessEvenWithAPlatformCode() {
		TenantContextHolder.set(LxTenant.actingAs(LxTenant.of(1L, "platform", IsolationMode.ROW, 0), "operator"));
		byte[] csv = "typeCode,label,value,sortNo,status,remark\ntenant_status,外部,NEW,2,ACTIVE,"
			.getBytes(StandardCharsets.UTF_8);
		assertThatThrownBy(() -> this.dictImportService.importCsv(csv, true))
			.isInstanceOf(ServiceException.class).extracting(ex -> ((ServiceException) ex).getCode())
			.isEqualTo(ErrorCode.FORBIDDEN.getCode());
	}

	@Test
	void pageAndExportTreatFiltersAsLiteralText() {
		this.dictTypeCommandService.create(typeCmd("sale_off", "消费折扣"));
		this.dictTypeCommandService.create(typeCmd("salexoff", "其他"));
		this.dictItemCommandService.create(itemCmd("sale_off", "优惠 50%", "A_B", 3));
		this.dictItemCommandService.create(itemCmd("sale_off", "优惠 500", "AXB", 4));
		DictPageQuery query = new DictPageQuery();
		query.setTypeCode("sale_off");
		query.setKeyword("%");
		assertThat(this.dictItemQueryService.page(query).records()).extracting(DictItemVO::getValue)
			.containsExactly("A_B");
		assertThat(this.dictItemQueryService.listForExport("sale_off", " a_b ", null))
			.extracting(DictItemVO::getValue).containsExactly("A_B");
		assertThat(this.dictTypeQueryService.tree("sale_off", null)).hasSize(1);
	}

	@Test
	void importErrorsCountBlankLinesInTheOriginalFileAndRejectTheWholeFile() {
		byte[] csv = ("typeCode,label,value,sortNo,status,remark\r\n\r\n"
			+ "tenant_status,试用,TRIAL,1,ACTIVE,\"第一行\n第二行\"\n"
			+ "tenant_status,无效,BAD,错,ACTIVE,").getBytes(StandardCharsets.UTF_8);
		DictImportResultVO result = this.dictImportService.importCsv(csv, false);
		assertThat(result.getFailureCount()).isOne();
		assertThat(result.getErrors().getFirst().getRowNumber()).isEqualTo(5);
		assertThat(this.dictItemQueryService.items("tenant_status")).hasSize(2);
	}

	@Test
	void batchAndImportDoNotIssueStatementsForEveryItem() {
		this.dictTypeCommandService.create(typeCmd("delivery_qa", "批量配送"));
		this.jdbcTemplate.update("""
			insert into lx_sys_dict_item (id, type_code, label, value, sort_no)
			select 42000+n,'delivery_qa','配送'||n,'DEL'||n,n from generate_series(1,10) n
			""");
		List<Long> ids = LongStream.rangeClosed(42001, 42010).boxed().toList();
		int one = this.statements.count(() -> this.dictItemCommandService.changeStatus(List.of(42001L), "DISABLED"));
		int ten = this.statements.count(() -> this.dictItemCommandService.changeStatus(ids, "DISABLED"));
		String header = "typeCode,label,value,sortNo,status,remark\n";
		StringBuilder csv = new StringBuilder(header);
		for (int index = 1; index <= 10; index++) {
			csv.append("delivery_qa,配送,DEL").append(index).append(",2,ACTIVE,\n");
		}
		int upsert = this.statements.count(() -> assertThat(this.dictImportService.importCsv(
			csv.toString().getBytes(StandardCharsets.UTF_8), true).getUpdateCount()).isEqualTo(10));
		int deleted = this.statements.count(() -> this.dictItemCommandService.batchDelete(ids));
		log.info("DICT_SQL status1={} status10={} upsert10={} delete10={}", one, ten, upsert, deleted);
		assertThat(ten).isEqualTo(one);
		assertThat(upsert).isLessThanOrEqualTo(5);
		assertThat(deleted).isLessThanOrEqualTo(4);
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
