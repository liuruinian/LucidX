import { readdirSync, readFileSync, statSync } from 'node:fs';
import { extname, join, resolve } from 'node:path';
import { cwd } from 'node:process';
import { describe, expect, it } from 'vitest';

const srcRoot = resolve(cwd(), 'src');
const tokenRoot = join(srcRoot, 'styles', 'tokens');
const productionExtensions = new Set(['.ts', '.vue', '.scss', '.css']);

function collectProductionFiles(directory: string): string[] {
  return readdirSync(directory).flatMap((entry) => {
    const path = join(directory, entry);
    if (statSync(path).isDirectory()) {
      return collectProductionFiles(path);
    }

    if (!productionExtensions.has(extname(entry)) || /\.(test|spec)\.ts$/.test(entry)) {
      return [];
    }

    return [path];
  });
}

function read(path: string) {
  return readFileSync(path, 'utf8');
}

describe('design token architecture', () => {
  it('does not keep legacy scoc token names', () => {
    const files = collectProductionFiles(srcRoot);
    const legacyFiles = files.filter((path) => read(path).includes('--scoc-'));

    expect(legacyFiles).toEqual([]);
  });

  it('keeps primitive tokens out of components and pages', () => {
    const files = collectProductionFiles(srcRoot);
    const leakedFiles = files.filter(
      (path) => !path.startsWith(tokenRoot) && /--p-[\w-]+/.test(read(path)),
    );

    expect(leakedFiles).toEqual([]);
  });

  it('defines both light and dark semantic themes', () => {
    const semantic = read(join(tokenRoot, 'semantic.scss'));

    expect(semantic).toContain('--c-canvas: #eef2f4');
    expect(semantic).toContain(":root[data-theme='dark']");
    expect(semantic).toContain('--c-canvas: #0b0f11');
  });

  it('keeps continuous loading motion optional without removing status feedback', () => {
    const button = read(join(srcRoot, 'components', 'ui', 'LxButton.vue'));
    const table = read(join(srcRoot, 'components', 'data', 'LxDataTable.vue'));

    for (const component of [button, table]) {
      expect(component).toContain('@media (prefers-reduced-motion: reduce)');
      expect(component).toContain('animation: none');
    }
    expect(button).toContain('opacity: 0');
    expect(button).toContain('aria-busy');
    expect(table).toContain('aria-busy');
  });
});
