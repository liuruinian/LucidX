import js from '@eslint/js';
import boundaries from 'eslint-plugin-boundaries';
import vue from 'eslint-plugin-vue';
import globals from 'globals';
import tseslint from 'typescript-eslint';

/**
 * 分层边界（设计 4.3）：
 *   ui        → 只准 vue / reka-ui / lucide / styles / shared
 *   data      → ui / composables
 *   patterns  → ui / data
 *   views     → 以上全部 + api / stores / router
 *
 * 规则只约束项目内元素，第三方依赖统一放行（allowUnstructuredDependencies），
 * 否则每个新引入的 UI 库都要改一次白名单。
 */
export default tseslint.config(
  {
    ignores: [
      'dist/**',
      'coverage/**',
      'node_modules/**',
      'test-results/**',
      'playwright-report/**',
    ],
  },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  ...vue.configs['flat/recommended'],
  {
    files: ['**/*.vue'],
    languageOptions: {
      parserOptions: {
        parser: tseslint.parser,
        extraFileExtensions: ['.vue'],
      },
    },
    rules: {
      // 模板格式由 Prettier 统一负责，避免两套格式化规则互相覆盖。
      'vue/attributes-order': 'off',
      'vue/html-closing-bracket-newline': 'off',
      'vue/html-indent': 'off',
      'vue/html-self-closing': 'off',
      'vue/max-attributes-per-line': 'off',
      'vue/multiline-html-element-content-newline': 'off',
      'vue/singleline-html-element-content-newline': 'off',
    },
  },
  {
    files: ['**/*.{ts,tsx,vue}'],
    languageOptions: {
      globals: { ...globals.browser },
    },
    plugins: { boundaries },
    settings: {
      'import/resolver': {
        typescript: { project: './tsconfig.json', alwaysTryTypes: true },
      },
      'boundaries/include': ['**/*.{ts,tsx,vue}'],
      'boundaries/elements': [
        { type: 'shared', pattern: 'src/shared/**', partialMatch: false },
        { type: 'styles', pattern: 'src/styles/**', partialMatch: false },
        { type: 'types', pattern: 'src/types/**', partialMatch: false },
        { type: 'ui', pattern: 'src/components/ui/**', partialMatch: false },
        { type: 'data', pattern: 'src/components/data/**', partialMatch: false },
        { type: 'patterns', pattern: 'src/components/patterns/**', partialMatch: false },
        { type: 'composables', pattern: 'src/composables/**', partialMatch: false },
        { type: 'directives', pattern: 'src/directives/**', partialMatch: false },
        { type: 'layouts', pattern: 'src/layouts/**', partialMatch: false },
        { type: 'router', pattern: 'src/router/**', partialMatch: false },
        { type: 'stores', pattern: 'src/stores/**', partialMatch: false },
        { type: 'api', pattern: 'src/api/**', partialMatch: false },
        { type: 'views', pattern: 'src/views/**', partialMatch: false },
      ],
    },
    rules: {
      'boundaries/dependencies': [
        'error',
        {
          default: 'disallow',
          checkAllOrigins: false,
          message: '跨层引用违反设计 4.3：ui 不碰 api/stores，data/patterns 不碰 api/stores',
          policies: [
            {
              from: { element: { type: 'ui' } },
              allow: { to: { element: { types: ['ui', 'styles', 'shared', 'types'] } } },
            },
            {
              from: { element: { type: 'data' } },
              allow: {
                to: {
                  element: { types: ['data', 'ui', 'composables', 'styles', 'shared', 'types'] },
                },
              },
            },
            {
              from: { element: { type: 'patterns' } },
              allow: {
                to: { element: { types: ['patterns', 'data', 'ui', 'styles', 'shared', 'types'] } },
              },
            },
            {
              from: { element: { type: 'composables' } },
              allow: { to: { element: { types: ['composables', 'styles', 'shared', 'types'] } } },
            },
            {
              from: { element: { type: 'directives' } },
              allow: { to: { element: { types: ['directives', 'stores', 'shared', 'types'] } } },
            },
            {
              from: { element: { type: 'layouts' } },
              allow: {
                to: {
                  element: {
                    types: [
                      'layouts',
                      'ui',
                      'data',
                      'patterns',
                      'composables',
                      'router',
                      'stores',
                      'styles',
                      'shared',
                      'types',
                    ],
                  },
                },
              },
            },
            {
              from: { element: { type: 'router' } },
              allow: {
                to: {
                  element: { types: ['router', 'layouts', 'views', 'stores', 'shared', 'types'] },
                },
              },
            },
            {
              from: { element: { type: 'stores' } },
              allow: { to: { element: { types: ['stores', 'api', 'shared', 'types'] } } },
            },
            {
              from: { element: { type: 'api' } },
              allow: { to: { element: { types: ['api', 'shared', 'types'] } } },
            },
            {
              from: { element: { type: 'views' } },
              allow: {
                to: {
                  element: {
                    types: [
                      'views',
                      'ui',
                      'data',
                      'patterns',
                      'composables',
                      'directives',
                      'layouts',
                      'router',
                      'stores',
                      'api',
                      'styles',
                      'shared',
                      'types',
                    ],
                  },
                },
              },
            },
            {
              from: { element: { type: 'shared' } },
              allow: { to: { element: { types: ['shared', 'types'] } } },
            },
            {
              from: { element: { type: 'styles' } },
              allow: { to: { element: { types: ['styles'] } } },
            },
          ],
        },
      ],
    },
  },
  {
    files: ['*.config.{ts,js}', 'scripts/**/*.mjs'],
    languageOptions: { globals: { ...globals.node } },
  },
);
