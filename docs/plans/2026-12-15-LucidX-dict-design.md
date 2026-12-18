# LucidX 字典管理模块设计

- 日期：2026-12-15
- 状态：已确认，待实施
- 范围：完整后端 + 前端
- 方案：独立字典类型 + 字典项双表模型

## 1. 目标

将当前 localStorage 演示升级为真实、可复用、体验完整的企业级字典模块：

- 全局共享字典类型与字典项。
- 左侧类型树、右侧字典项的高效维护界面。
- 真实 PostgreSQL 持久化与权限控制。
- CSV 导入导出、批量操作、结构化错误反馈。
- 提供 `useDict` 缓存，供其他业务页面复用。
- 保持现有 Framed Sheet 视觉体系与 light/dark/响应式能力。

## 2. 已确认决策

| 议题     | 决策                                         |
|--------|--------------------------------------------|
| 落地范围   | 完整后端 + 前端                                  |
| 数据归属   | 全局共享，无 `tenant_id`                         |
| 类型模型   | 独立 `lx_sys_dict_type` + `lx_sys_dict_item` |
| 内置保护   | 内置类型不可删除、不可改编码；内置项不可改值                     |
| 体验优先级  | 分组检索、表单反馈、批量/导入导出、查询 API 与缓存               |
| 导入格式   | CSV，UTF-8 BOM                              |
| 缓存 TTL | 5 分钟，写操作后失效                                |

## 3. 领域模型

### 3.1 `lx_sys_dict_type`

| 字段              | 类型           | 说明                  |
|-----------------|--------------|---------------------|
| `id`            | BIGINT       | 雪花主键                |
| `type_code`     | VARCHAR(64)  | 类型编码，全局唯一           |
| `type_name`     | VARCHAR(128) | 类型名称                |
| `description`   | VARCHAR(255) | 类型说明                |
| `system_flag`   | BOOLEAN      | 是否系统内置              |
| `status`        | VARCHAR(16)  | `ACTIVE / DISABLED` |
| `created_by/at` | 审计字段         | 创建人与时间              |
| `updated_by/at` | 审计字段         | 更新人与时间              |

唯一索引：`uk_lx_dict_type_code ON lx_sys_dict_type(type_code)`（物理删除后编码可复用）。

### 3.2 `lx_sys_dict_item`

| 字段              | 类型           | 说明                  |
|-----------------|--------------|---------------------|
| `id`            | BIGINT       | 雪花主键                |
| `type_code`     | VARCHAR(64)  | 所属类型编码              |
| `label`         | VARCHAR(128) | 显示标签                |
| `value`         | VARCHAR(128) | 实际值                 |
| `sort_no`       | INT          | 排序，默认 0             |
| `status`        | VARCHAR(16)  | `ACTIVE / DISABLED` |
| `remark`        | VARCHAR(255) | 备注                  |
| `created_by/at` | 审计字段         | 创建人与时间              |
| `updated_by/at` | 审计字段         | 更新人与时间              |

唯一索引：`uk_lx_dict_item_type_value ON lx_sys_dict_item(type_code,value)`（物理删除后值可复用）。

普通索引：`idx_lx_dict_item_type ON lx_sys_dict_item(type_code,sort_no)`。

两张表均为全局表，加入 `lucidx.tenant.ignore-tables`，由配置测试守护。

## 4. 内置数据与保护规则

初始化种子：

- `tenant_status`：启用 `ACTIVE`、停用 `DISABLED`。
- `data_scope`：本人 `SELF`、全部 `ALL`。

规则：

- `system_flag=true` 的类型不可删除，不可修改 `type_code`。
- `system_flag=true` 类型下的字典项不可删除，不可修改 `value`。
- 内置对象允许修改名称、标签、排序、状态、备注等展示字段。
- 自定义类型下存在字典项时禁止删除，提示先迁移或删除子项。
- 保护规则在领域层强制执行，前端禁用只是体验优化。

## 5. API 契约

统一前缀 `/system/dict`，继续使用 `R<T>` 与 `PageResult<T>`。

### 5.1 类型

- `GET /type/tree`：类型树与数量。
- `POST /type`：新建类型。
- `PUT /type`：修改类型。
- `DELETE /type/{id}`：删除自定义类型。

### 5.2 字典项

- `GET /page`：分页，支持 `typeCode/keyword/status/pageNum/pageSize/orderBy/orderDirection`。
- `GET /{typeCode}/items`：按类型读取启用字典项，供 `useDict` 与业务组件使用。
- `POST /`：新建字典项。
- `PUT /`：修改字典项。
- `DELETE /{id}`：删除字典项。
- `POST /import`：CSV 导入。
- `GET /export`：CSV 导出。

### 5.3 权限

- 读取：`system:dict:list`。
- 新建：`system:dict:create`。
- 修改：`system:dict:update`。
- 删除：`system:dict:delete`。
- 导入：同时要求 `system:dict:create` 与 `system:dict:update`。
- 导出：`system:dict:list`。

类型管理复用字典权限，不新增菜单资源。

## 6. COLA 分层

沿用现有四层：

- `adapter/web`：`DictTypeController`、`DictItemController`。
- `app/dto`、`app/service`、`app/vo`：Cmd、Query、Service、VO。
- `domain/model/entity`：`DictType`、`DictItem` 及保护规则。
- `domain/gateway`：持久化端口。
- `infrastructure/dataobject`、`mapper`、`gateway/impl`：MyBatis-Plus 实现。

事务边界放在 app service；Gateway 只负责单表持久化与唯一约束翻译。

## 7. 前端交互

### 7.1 布局

- 左侧类型树：搜索、全部类型、类型列表、数量、新建类型。
- 右侧工作区：类型标题、说明、新建字典项、筛选、批量操作、表格、分页。
- 新建/编辑使用右侧抽屉。

### 7.2 检索与批量

- 类型树支持关键字与状态筛选。
- 字典项支持标签、值、状态筛选。
- 批量支持启停、删除、导出。
- 表格支持排序、分页、加载骨架、空态、错误重试。

### 7.3 表单与反馈

- 类型编码、标签、值必填与格式校验。
- 同类型值重复时即时提示。
- 内置字段禁用并显示原因。
- 删除前显示影响确认。
- 操作具备 loading、成功 toast、失败行内提示；失败保留输入。

### 7.4 响应式与可访问性

- 移动端类型树折叠为抽屉。
- 表格在窄屏转卡片列表。
- 键盘可完成主要操作，抽屉焦点受控，Esc 关闭。
- 状态同时使用文字与颜色。
- 触摸目标至少 44px。

## 8. CSV 导入导出

### 8.1 格式

列：`typeCode,label,value,sortNo,status,remark`。

文件编码：UTF-8 with BOM，避免 Excel 中文乱码。

### 8.2 导入规则

- 单次最多 1000 行。
- 导入前完整校验，返回逐行错误报告。
- 支持两种模式：
    - `CREATE_ONLY`：仅新增，冲突行报错。
    - `UPSERT`：新增或更新已存在记录。
- 内置项允许更新标签、排序、状态、备注，不允许改值。
- 返回成功数、更新数、失败数、错误行号与原因。
- 任一错误不写入部分数据，保证原子性。

### 8.3 导出

- 支持导出当前类型或全部类型。
- 导出字段与导入格式一致。
- 文件名包含类型编码与时间戳。

## 9. `useDict` 缓存

- 按 `typeCode` 缓存启用字典项。
- TTL 默认 5 分钟。
- 支持手动刷新。
- 内存 + sessionStorage，避免刷新页面后频繁请求。
- 新增、修改、删除、启停、导入后失效对应类型缓存。
- store 只调用 `api/`，不直接使用 axios。

## 10. 错误与异常

| 场景        | 处理                                        |
|-----------|-------------------------------------------|
| 类型编码重复    | `CONFLICT`，指出类型编码                         |
| 同类型值重复    | `CONFLICT`，指出类型与值                         |
| 内置对象受保护操作 | `OPERATION_REJECTED`，说明保护原因               |
| 类型下仍有字典项  | 拒绝删除，提示先处理子项                              |
| 导入行错误     | 结构化行级报告，不静默跳过                             |
| 关键字搜索     | `lower(column) like lower(?)`，避免 PG 大小写问题 |
| 未捕获异常     | 统一 `R` 错误体，不泄露堆栈                          |

## 11. 测试与验收

### 11.1 后端

- 领域单测：编码规范、内置保护、状态转换、删除规则。
- PG 集成测试：唯一索引、物理删除后复用、分页筛选、导入原子性、类型删除保护。
- 迁移测试：新表、审计列、种子数据、重复执行幂等。
- 权限链路：无权限 403、有权限 200。
- 配置测试：全局表加入租户忽略清单。

### 11.2 前端

- 类型树搜索、切换、数量展示。
- 抽屉表单校验、重复值提示、内置字段禁用。
- 批量选择、启停、删除、导出。
- CSV 导入错误报告与成功反馈。
- `useDict` TTL 与写后失效。
- 空态、加载、错误、移动端响应式。

### 11.3 最终验收

- 数据真实写入云端 PostgreSQL，刷新不丢失。
- 平台管理员可维护全部字典。
- 普通租户按 `system:dict:*` 权限访问。
- 现有后端 16 模块构建、前端单测、lint、type-check、format、build 与 E2E 门禁保持通过。

## 12. 不在本轮范围

- 字典版本与审计回滚。
- 租户私有字典扩展。
- Excel 导入导出。
- 字典自定义字段与 schema 渲染。
- 可视化拖拽排序。
