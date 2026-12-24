# LucidX Admin Design System

状态：Phase B 基线  
适用：LucidX 管理后台、运营台、配置页与内部开发者工具  
模式：Operate（任务完成、扫描效率、一致性与可访问性优先）

## 1. 设计目标

LucidX 的界面应当让企业管理员和平台运营人员立即理解当前工作空间、数据范围与可执行操作。设计系统不追求装饰性表达，而是建立可预测的控件、状态、密度与反馈。

- **熟悉优先**：使用标准导航、表格、表单、弹窗与分页模式。
- **语义优先**：颜色、尺寸、间距、焦点和动效必须来自 token。
- **状态完整**：每个交互控件都要有 default、hover、focus-visible、active、disabled、loading、error 与 empty 状态。
- **可访问性**：以 WCAG 2.2 AA 为目标，键盘可完成全部流程，屏幕阅读器可理解状态与层级。
- **租户清晰**：指标、列表与工作空间必须明确“当前租户”或“平台范围”。

## 2. Token 架构

实现位于 [primitive.scss](lucidx-fe/src/styles/tokens/primitive.scss) 与 [semantic.scss](lucidx-fe/src/styles/tokens/semantic.scss)。

- `--p-*`：原子值，只定义颜色、字号、行高、间距、圆角、阴影与动效时长。
- `--c-*`：语义值，组件与页面唯一可使用的 token。
- 主题、密度与 reduced-motion 只在语义层切换。
- 禁止组件和页面直接引用 `--p-*`、硬编码 hex、字体族或私有间距。

## 3. 色彩与表面

### 3.1 表面层级

| 层级 | Token | 用途 |
| --- | --- | --- |
| 画布 | `--c-canvas` | 应用背景 |
| 框架 | `--c-frame`、`--c-frame-deep` | 侧栏、顶栏、次级框架 |
| 工作页 | `--c-paper` | 表格、表单、弹窗与内容 sheet |
| 下沉面 | `--c-sunken` | 分页底栏、空态图标、禁用背景 |
| 悬停 / 按下 | `--c-hover`、`--c-pressed` | 交互反馈 |

### 3.2 文字与线条

- 主文字：`--c-ink-900`
- 次主文字：`--c-ink-700`
- 辅助文字：`--c-ink-600`、`--c-ink-500`
- 弱化文字：`--c-ink-400`
- 默认边框：`--c-line`
- 强边框：`--c-line-strong`
- 控件边框：`--c-control-border`

正文与辅助文字必须满足 AA 对比度；不能用低对比度灰色表达关键错误或状态。

### 3.3 品牌与状态

- 品牌：`--c-brand-600`、`--c-brand-700`、`--c-brand-50`
- 主操作：`--c-primary-bg` / `--c-on-primary`
- 成功：`--c-success-fg` / `--c-success-bg`
- 警告：`--c-warning-fg` / `--c-warning-bg`
- 危险：`--c-danger-fg` / `--c-danger-bg`
- 信息：`--c-info-fg` / `--c-info-bg`

品牌色只用于当前选择、主要动作、焦点和关键状态，不作为大面积装饰。

### 3.4 深色主题

深色主题通过 `:root[data-theme='dark']` 切换语义 token。组件不得单独判断主题；主题切换按钮使用 `aria-pressed` 表示当前深色状态，并提供“切换到深色/浅色”的可访问名称。

## 4. 字体与排版

### 4.1 字体族

- 界面：`--c-font-ui`，IBM Plex Sans 优先，中文使用系统无衬线回退。
- 编码、ID、摘要：`--c-font-mono`，IBM Plex Mono 优先。

等宽字体只用于真实编码、ID、哈希、路由或测量数据。

### 4.2 字阶

| Token | 值 | 典型用途 |
| --- | --- | --- |
| `--c-text-xs` | 11px | 极少量辅助标签 |
| `--c-text-sm` | 12px | 表格头、辅助说明、编码 |
| `--c-text-md` | 13px | 紧凑控件、元数据 |
| `--c-text-lg` | 14px | 正文、表格单元格、控件 |
| `--c-text-xl` | 16px | 章节标题 |
| `--c-text-2xl` | 22px | 页面标题 |
| `--c-text-3xl` | 28px | 工作台关键指标 |

行高使用 `--c-lh-tight`、`--c-lh-snug`、`--c-lh-normal`。标题保持明显层级，正文避免过长行宽。

## 5. 间距、密度与形状

### 5.1 间距

使用 `--c-s1` 至 `--c-s16`，基于 4px 基线：

`4 / 8 / 12 / 16 / 20 / 24 / 32 / 40 / 48 / 64`

- 结构间距优先使用 8、16、24、32、48、64。
- 组件内部间距优先使用 4、8、12、16、20。
- 不用任意像素值微调布局。

### 5.2 密度

- 标准控件：`--c-h-control` 32px。
- 小控件：`--c-h-control-sm` 28px。
- 大控件：`--c-h-control-lg` 36px。
- 标准行高：`--c-h-row` 48px。
- 紧凑行高：`--c-h-row-compact` 40px。
- 粗指针设备自动提升控件高度，保证触控目标。

### 5.3 圆角与阴影

- 圆角：`--c-r-xs`、`--c-r-sm`、`--c-r-md`、`--c-r-lg`、`--c-r-sheet`。
- 阴影只用于浮层：`--c-e1`、`--c-e2`、`--c-e3`。
- 禁止用零偏移彩色光晕或重阴影装饰普通内容。

## 6. 焦点与可访问性

- 所有可交互元素必须有可见 `:focus-visible`。
- 默认焦点环：2px `--c-brand-500`，偏移 2px；输入框使用 `--c-focus-ring`。
- 图标按钮必须有 `aria-label`。
- 状态变化使用 `aria-busy`、`role="status"`、`role="alert"` 或 `aria-live`。
- 表格滚动容器可键盘聚焦，并带有说明性标签。
- 分页当前页使用 `aria-current="page"`。
- 表单错误必须与控件关联，不能只依赖颜色。
- 移动导航激活路由后，焦点移动到主内容区，避免留在 `inert` 抽屉内。

## 7. 动效

- 动效只表达状态变化：hover、focus、展开、加载与转场。
- 默认时长：`--c-dur-fast` 120ms、`--c-dur-base` 180ms、`--c-dur-slow` 240ms。
- 缓动：`--c-ease`。
- `prefers-reduced-motion: reduce` 时停止 spinner、skeleton 与持续动画。
- 停止动效后仍须保留文字、`aria-busy` 和状态区域，不能丢失加载反馈。
- 按钮加载通过 `role="status"` 与 `aria-live="polite"` 静态播报，不改变按钮可访问名称。

## 8. 布局与导航

- 桌面采用侧栏 + 顶栏 + 工作页 sheet。
- 侧栏宽度：`--c-w-sidebar`。
- 顶栏高度：`--c-h-topbar`。
- 工作页内容间距：`--c-content-pad`。
- 移动端在 900px 以下切换为抽屉导航。

### 8.1 移动抽屉

- 关闭时设置 `inert` 与 `aria-hidden="true"`。
- 打开时使用 `role="dialog"`、`aria-modal="true"`，焦点进入关闭按钮。
- Tab / Shift+Tab 限制在抽屉内。
- Escape 关闭并恢复焦点到打开按钮。
- 抽屉打开时锁定背景滚动，并使主体 `inert`。
- 顶栏保留当前工作空间编码，避免移动端失去租户上下文。
- 激活导航路由后关闭抽屉，并将焦点移到主内容区。

## 9. 核心组件

### 9.1 按钮 `LxButton`

- 变体：`primary`、`secondary`、`ghost`、`danger`。
- 尺寸：`sm`、`md`、`lg`。
- 加载时禁用原生按钮并设置 `aria-busy`。
- 加载状态通过独立的静态 live region 播报，reduced-motion 下仍保留。
- 图标按钮使用 `iconOnly` 并提供可访问名称。
- 危险操作必须经过确认，不能只靠颜色表达。

### 9.2 输入与选择

- `LxInput` 支持 `invalid`、`disabled`、`clearable` 与密码显隐。
- 输入框焦点同时改变边框与焦点环。
- 清除和密码显隐按钮必须有明确 `aria-label`。
- `LxSelect` 保持与输入框一致的高度、圆角和焦点语义。

### 9.3 表格 `LxDataTable`

- 支持标准与紧凑密度。
- 表头支持服务端排序，并使用 `aria-sort`。
- 排序字段由后端白名单控制，URL 恢复后必须同步表头排序语义。
- 加载时显示 skeleton，并设置 `aria-busy`。
- 空态区分“暂无数据”和“无匹配结果”。
- 操作列可使用 `width: 'auto'`，只容纳当前可见动作。
- 只读视图不得保留写操作空间。
- 列表可通过 `scrollMemoryKey` 在返回时恢复表格滚动位置。
- 滚动位置在组件卸载和 `pagehide` 时保存，覆盖刷新与离开页面。

### 9.4 分页 `LxPagination`

- 显示当前范围与总数。
- 支持每页条数、上一页/下一页和页码跳转。
- 移动端保留核心翻页能力，隐藏次要页码按钮。
- 当前页使用 `aria-current`。

### 9.5 弹窗与抽屉 `LxDialog` / `LxDrawer`

- 默认居中，右侧抽屉用于详情或较宽任务。
- 必须提供标题；描述缺失时仍保留可访问关联。
- 支持 `dismissible` 与 `closeOnOutside` 控制。
- 关闭按钮、Escape 和外部点击行为必须一致。
- 长内容在 body 区域滚动，footer 保持可见。

### 9.6 页面标题与空态

- `LxPageHeader` 用于页面标题、说明、元数据、操作与 tabs。
- `LxEmptyState` 用于 empty、error、forbidden、loading。
- 空态必须说明下一步，不能只显示“无数据”。

## 10. 列表状态与恢复

核心列表必须：

- 将筛选、分页和排序同步到 URL，使用列表专属前缀。
- 刷新或分享链接后恢复已提交查询条件。
- 浏览器前进/后退时重新加载对应数据。
- 返回列表时恢复表格滚动位置。
- 筛选无结果与真正无数据使用不同文案。
- 操作列宽度随可见动作变化。
- 同一路由的多张表使用各自 URL 前缀，互不触发重载。
- API Key 页签通过 `tab` 查询参数持久化，并跟随浏览器前进/后退。
- 浏览器导航触发的读取失败必须显示当前列表错误与重试入口。
- 排序必须端到端生效，不能只记录 URL。

URL 状态不是草稿输入框；只有用户提交的筛选才写入 URL。

## 11. 文案规范

- 控件名称描述动作：“新建用户”“保存修改”“重新加载”。
- 错误说明问题与恢复方式，不暴露堆栈、SQL 或内部架构。
- 指标必须注明“当前租户”或“平台范围”。
- 角色优先显示人类可读名称，角色编码作为次要信息。
- 不用“操作成功”替代具体结果，不用“出错了”替代可执行说明。

## 12. 实施与验证

新增页面必须：

1. 复用 `--c-*` token 和 `Lx*` 组件。
2. 覆盖 default、hover、focus、disabled、loading、error、empty。
3. 完成键盘-only 流程。
4. 在 390px 与桌面宽度检查溢出、焦点和文案。
5. 通过类型检查、Lint、单元测试、格式检查、生产构建与 UI 夹具测试。
6. 对持续动画验证 reduced-motion 静态反馈。

机械 token 约束由 [tokens.test.ts](lucidx-fe/src/styles/tokens.test.ts) 固化；组件行为由对应 Vitest 与 Playwright 用例验证。
