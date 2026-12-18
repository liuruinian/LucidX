import { spawnSync } from 'node:child_process';
import { realpathSync } from 'node:fs';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

// Windows 盘符大小写会形成不同的 ESM URL，统一真实路径后再进入 Vitest。
const root = realpathSync.native(fileURLToPath(new URL('../', import.meta.url)));
const result = spawnSync(
  process.execPath,
  [resolve(root, 'node_modules/vitest/vitest.mjs'), ...process.argv.slice(2)],
  { cwd: root, stdio: 'inherit', env: { ...process.env, PWD: root } },
);

if (result.error) {
  console.error('启动 Vitest 失败：', result.error.message);
}
process.exitCode = result.status ?? 1;
