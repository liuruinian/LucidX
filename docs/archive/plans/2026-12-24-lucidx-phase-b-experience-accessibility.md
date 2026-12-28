# LucidX Phase B Experience and Accessibility Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Bring the admin experience to a consistent, keyboard-accessible WCAG 2.2 AA baseline without changing the established COLA/BFF/JWT/ROW architecture.

**Architecture:** Reuse the existing Vue 3, TypeScript, Pinia, Reka UI and semantic token system. Add small shared composables/stores for focus trapping, URL table state, scroll memory and workspace shortcuts; then apply them to the layout, workspace and core list pages.

**Tech Stack:** Vue 3, TypeScript, Vite, Pinia, Vue Router, TanStack Table, Reka UI, Vitest, Playwright, SCSS design tokens.

**Spec:** [LucidX SaaS 平台成熟化设计](../specs/2026-12-24-lucidx-saas-maturity-design.md)

## Global Constraints

- Audience: enterprise tenant administrators, platform operators and internal developers using dense admin UI.
- Mode: Operate; familiarity, scanability, consistency and task completion outrank decorative expression.
- Accessibility target: WCAG 2.2 AA, including keyboard focus, screen-reader semantics, reduced motion and 390px layouts.
- Keep BFF HttpOnly Cookie + CSRF, JWT, ROW tenant isolation and existing API contracts unchanged.
- Reuse `--c-*` semantic tokens and `Lx*` components; no new UI framework or styling system.
- No backend schema or service contract changes in Phase B.
- New behavior requires failing tests first and regression coverage.
- No Git mutations unless explicitly requested; Phase A commit `61ca714` is the baseline.

## Review Focus

- A closed mobile drawer must be inert and hidden from assistive technology; opening it must move focus, trap Tab, close on Escape and restore focus.
- Reduced-motion users must still receive visible text, `aria-busy` and status feedback when spinners or skeletons stop moving.
- Workspace metrics must state whether they are current-tenant or platform scope, and custom role codes must not replace available human-readable role names.
- Browser back/refresh must restore list filters, page, sort and table scroll without replaying stale requests or resetting the user's work.
- Read-only list views must not reserve action-column space for hidden write actions.

---

### Task 1: Mobile navigation accessibility

**Files:**

- Modify: `lucidx-fe/src/layouts/BasicLayout.vue`
- Modify: `lucidx-fe/src/layouts/BasicLayout.test.ts`
- Create: `lucidx-fe/e2e/navigation-ui.spec.ts`

**Interfaces:**

- Produces: `openMobileNavigation()`, `closeMobileNavigation(restoreFocus = true)`, focus trap inside the sidebar.
- Consumes: existing `mobileOpen`, `SidebarMenu`, `useRoute`, `useRouter`.

- [x] **Step 1: Write failing tests**
  - Unit: closed mobile sidebar has `inert` and `aria-hidden`; opening focuses the close button, sets body scroll lock, makes the background inert, traps Tab, closes on Escape and restores focus to the opener.
  - Playwright: 390px keyboard-only navigation completes open → Tab cycle → Escape → focus return without page overflow.
- [x] **Step 2: Run tests and verify failure**
  - `npm.cmd --prefix lucidx-fe run test:unit -- BasicLayout.test.ts`
  - Expected: FAIL because the current layout only toggles a CSS transform.
- [x] **Step 3: Implement accessible drawer behavior**
  - Add mobile media-query state, refs for opener/sidebar/close button, focus trap, scroll lock and inert/aria-hidden bindings.
- [x] **Step 4: Run tests and verify pass**
  - Unit and Playwright navigation tests pass.

### Task 2: Motion and theme semantics

**Files:**

- Modify: `lucidx-fe/src/components/ui/LxButton.vue`
- Modify: `lucidx-fe/src/components/data/LxDataTable.vue`
- Modify: `lucidx-fe/src/layouts/BasicLayout.vue`
- Modify: `lucidx-fe/src/components/ui/components.test.ts`
- Modify: `lucidx-fe/src/components/data/data.test.ts`
- Modify: `lucidx-fe/src/styles/tokens.test.ts`

**Interfaces:**

- Produces: static reduced-motion loading feedback with screen-reader text; theme toggle exposes `aria-pressed`.

- [x] **Step 1: Write failing tests**
  - Loading button keeps an accessible loading label and visible text under reduced motion.
  - Table skeleton remains present but non-animated under reduced motion.
  - Theme toggle exposes pressed state and an explicit target-theme label.
- [x] **Step 2: Run tests and verify failure**
  - Expected: FAIL because loading hides slotted text and the theme toggle lacks pressed semantics.
- [x] **Step 3: Implement motion/theme fixes**
  - Add reduced-motion component rules, loading sr-only text and theme `aria-pressed`; keep existing token-based durations.
- [x] **Step 4: Run tests and verify pass**
  - Component and token tests pass.

### Task 3: Workspace information architecture and shortcuts

**Files:**

- Create: `lucidx-fe/src/stores/workspace.ts`
- Create: `lucidx-fe/src/stores/workspace.test.ts`
- Create: `lucidx-fe/src/views/WorkspaceView.test.ts`
- Modify: `lucidx-fe/src/views/WorkspaceView.vue`
- Modify: `lucidx-fe/src/layouts/BasicLayout.vue`

**Interfaces:**

- Produces: `useWorkspaceStore().togglePin(resourceCode)`, `recordVisit(resourceCode)`, `pinned`, `recent`.
- Consumes: existing auth profile, menu tree and role page API.

- [x] **Step 1: Write failing tests**
  - Metrics render `当前租户` or `平台范围` scope labels.
  - Role display prefers fetched `roleName` and keeps `roleCode` secondary.
  - Shortcuts support pin/unpin, recent visits and deterministic default entries.
  - Mobile topbar keeps the current workspace identity visible.
- [x] **Step 2: Run tests and verify failure**
  - Expected: FAIL because the workspace currently shows raw role codes and a static first-six list.
- [x] **Step 3: Implement workspace IA**
  - Add persisted shortcut store, role-name mapping with safe fallback, scoped metrics and mobile identity.
- [x] **Step 4: Run tests and verify pass**
  - Store and workspace tests pass.

### Task 4: List URL state, scroll memory, empty states and action width

**Files:**

- Modify: `lucidx-fe/src/composables/useTable.ts`
- Modify: `lucidx-fe/src/composables/useTable.test.ts`
- Modify: `lucidx-fe/src/components/data/LxDataTable.vue`
- Modify: `lucidx-fe/src/components/data/tableTypes.ts`
- Modify: `lucidx-fe/src/components/data/data.test.ts`
- Modify: core list pages under `lucidx-fe/src/views/system/{user,role,tenant,package,apikey,asset,file,notification}/index.vue`
- Modify: corresponding list tests where behavior changes

**Interfaces:**

- Produces: `useTable({ urlKey, fetchData, ... })` initializes and syncs page/size/sort/filters through router query.
- Produces: `LxDataTable` props `filtered?: boolean`, `scrollMemoryKey?: string`; `LxColumn.width` supports `'auto'`.
- Consumes: existing `LxTableQuery`, router and sessionStorage.

- [x] **Step 1: Write failing tests**
  - `useTable` restores valid query values, ignores invalid values, preserves unrelated query params and replaces rather than pushes history.
  - `LxDataTable` distinguishes empty vs filtered copy, restores saved scroll after loading and sizes auto action columns to visible content.
  - Core list tests prove URL restoration and read-only action width behavior.
- [x] **Step 2: Run tests and verify failure**
  - Expected: FAIL because table state is memory-only and action widths are fixed.
- [x] **Step 3: Implement shared list state**
  - Add guarded URL synchronization to `useTable`, scroll memory and empty/auto-width support to `LxDataTable`.
- [x] **Step 4: Apply to core lists**
  - Opt user, role, tenant, package, API Key, asset, file and notification lists into URL state and scroll memory; initialize local filter inputs from restored filters.
- [x] **Step 5: Run tests and verify pass**
  - Composables, shared table and core list tests pass.

### Task 5: Design system documentation

**Files:**

- Create: `DESIGN.md`
- Modify: `lucidx-fe/src/views/DesignSystemView.vue`

**Interfaces:**

- Produces: documented color, type, spacing, density, focus, motion, table, form, dialog and mobile drawer rules.

- [x] **Step 1: Draft `DESIGN.md` from existing tokens/components**
  - Document only the real system; do not invent new tokens or component variants.
- [x] **Step 2: Link the document from the design-system view**
- [x] **Step 3: Verify token compliance**
  - `tokens.test.ts`, format check and build pass.

### Task 6: Phase B regression and independent review

**Files:**

- Modify: `docs/implementation/README.md` if a Phase B implementation note is needed
- Modify: `.superpowers/sdd/2026-12-24-lucidx-phase-b-experience-accessibility/progress.md`

- [x] **Step 1: Run frontend gates**
  - `npm.cmd --prefix lucidx-fe run type-check`
  - `npm.cmd --prefix lucidx-fe run lint`
  - `npm.cmd --prefix lucidx-fe run test:unit`
  - `npm.cmd --prefix lucidx-fe run format:check`
  - `npm.cmd --prefix lucidx-fe run build`
  - `npm.cmd --prefix lucidx-fe run test:e2e:fixtures`
- [x] **Step 2: Run repository gates**
  - `python .github/scripts/check_secrets.py`
  - `python .github/scripts/check_baseline.py`
  - `git diff --check`
- [x] **Step 3: Independent review**
  - Dispatch a read-only reviewer for the complete Phase B diff against the spec and report correctness, accessibility, regression and missing-test findings.
- [x] **Step 4: Fix Critical/Important findings and rerun the full frontend suite**
