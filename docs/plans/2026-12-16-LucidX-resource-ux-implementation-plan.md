# LucidX 资源管理体验优化实施计划

依据 `docs/plans/2026-12-16-LucidX-resource-ux-design.md`，按“纯逻辑 → 表单 → 页面 → 后端可见性 → 验证”的顺序实施。

## 实施清单

- [x] 新增 `lucidx-fe/src/views/system/resource/resourceTree.ts`：树扁平化、计数、父节点路径选项、筛选剪枝保留祖先、展开集合工具。
- [x] 新增 `resourceTree.test.ts` 覆盖筛选保留祖先、命中计数、默认展开、父节点选项与展开工具。
- [x] 新增 `ResourceFormDialog.vue`：新建/编辑双模式、按类型动态字段、不可变摘要、字段校验与载荷组装；补表单单测。
- [x] 重写 `views/system/resource/index.vue`：树表展开/折叠、工具栏筛选与重置、类型感知列、行操作精简、删除禁用与确认弹窗、错误/空状态/toast。
- [x] 修正 `ResourceQueryServiceImpl.nav()` 应用 `visible` 过滤，并在 `ResourceServiceIntegrationTest` 新增隐藏菜单/目录用例。
- [x] 运行前端 `test:unit`、`lint`、`type-check`、`format:check`、`build` 与后端相关测试。
- [x] 启动/复用本地前后端，用真实浏览器复查浅色/深色与窄屏，并补充更新进度文档与设计文档状态。

## 验收要点

- 默认折叠菜单只展示目录与菜单；展开/收起、搜索保留祖先并高亮、计数正确。
- 按钮/接口无“新增下级”；有子节点删除禁用；删除失败原因留在弹窗内。
- 新建/编辑按 DIR/MENU/BUTTON/API 显示对应字段并拦截非法输入。
- 后端导航遵循 `visible=true`，种子数据导航结果不变。
