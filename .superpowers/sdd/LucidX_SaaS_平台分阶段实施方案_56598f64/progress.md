# SDD ledger — plan: C:\Users\13943\AppData\Roaming\Qoder\SharedClientCache\cache\plans\LucidX_SaaS_平台分阶段实施方案_56598f64.md

- Branch: feat/lucidx-saas-platform
- Existing user changes preserved: lucidx-auth/application.yaml and lucidx-bff/application.yaml contained development client-secret defaults before implementation.
- Pre-flight: no spec file beyond the approved plan; the approved plan is the binding specification.
- Pre-flight: stage 1 produces shared JWK and production validators consumed by stage 5 deployment templates; stage 2 produces codegen manifests/templates consumed by stage 3 example domain and stage 6 drift gate; stage 3 produces V7+ migrations consumed by stage 5 upgrade/restore and stage 6 fresh/upgrade acceptance.
- Task 0: Ruling: frontend commands must run with `lucidx-fe` as the working directory because npm `--prefix` is not honored consistently by this Windows npm installation — chosen to match the actual module layout — cost if wrong: none, this only affects local command invocation.
- Task 0: Environment note: an existing Vite dev server holds the rolldown native binding, so the first `npm ci` could not remove `node_modules`; recovery uses `npm install` in `lucidx-fe` without stopping the user process.
