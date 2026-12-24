<script lang="ts" setup>
import { ref } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import designDocumentUrl from '../../../DESIGN.md?url';

const inputValue = ref('LucidX');
const selected = ref('MENU');
</script>

<template>
  <div class="design-view">
    <LxPageHeader subtitle="Framed Sheet Workspace 的色彩、排版与组件规范。" title="设计系统">
      <template #actions>
        <a :href="designDocumentUrl" class="design-document-link" rel="noreferrer" target="_blank">
          查看完整设计规范
        </a>
      </template>
    </LxPageHeader>

    <section class="design-section">
      <div class="design-section__heading">
        <h2>色彩与表面</h2>
        <p>颜色只承担状态、数据和主操作语义。</p>
      </div>
      <div class="swatch-grid">
        <div class="swatch swatch--paper"><span>工作页</span><code>--c-paper</code></div>
        <div class="swatch swatch--frame"><span>框架</span><code>--c-frame</code></div>
        <div class="swatch swatch--ink"><span>主文字</span><code>--c-ink-900</code></div>
        <div class="swatch swatch--brand"><span>品牌强调</span><code>--c-brand-600</code></div>
      </div>
    </section>

    <section class="design-section">
      <div class="design-section__heading">
        <h2>控件与状态</h2>
        <p>统一 32px 控件高度、6px 圆角与可见焦点环。</p>
      </div>
      <div class="component-preview">
        <div class="preview-row">
          <LxButton variant="primary">主操作</LxButton>
          <LxButton variant="secondary">次要操作</LxButton>
          <LxButton variant="ghost">文字操作</LxButton>
          <LxButton variant="danger">危险操作</LxButton>
        </div>
        <div class="preview-row preview-row--fields">
          <LxInput v-model="inputValue" label="项目名称" />
          <LxSelect
            v-model="selected"
            :options="[
              { value: 'DIR', label: '目录' },
              { value: 'MENU', label: '菜单' },
              { value: 'BUTTON', label: '按钮' },
              { value: 'API', label: '接口' },
            ]"
            label="资源类型"
          />
        </div>
        <div class="preview-row">
          <LxStatusTag status="ACTIVE" />
          <LxStatusTag status="DISABLED" />
          <LxStatusTag status="PENDING" />
          <LxStatusTag status="EXPIRED" />
        </div>
      </div>
    </section>

    <section class="design-section">
      <div class="design-section__heading">
        <h2>字体层级</h2>
        <p>IBM Plex Sans 承担界面，IBM Plex Mono 只用于编码与 ID。</p>
      </div>
      <div class="type-preview">
        <div><span>页面标题 · 22 / 600</span><strong>菜单管理</strong></div>
        <div><span>章节标题 · 16 / 600</span><strong>权限资源</strong></div>
        <div>
          <span>正文 · 14 / 400</span>
          <p>维护菜单、按钮与 API 权限资源，构建统一的权限树。</p>
        </div>
        <div><span>编码 · 12 / 400</span><code>system:menu:create</code></div>
      </div>
    </section>
  </div>
</template>

<style lang="scss" scoped>
.design-view {
  display: grid;
  gap: var(--c-s8);
}

.design-document-link {
  display: inline-flex;
  height: var(--c-h-control);
  padding: 0 var(--c-s3);
  align-items: center;
  border: 1px solid var(--c-control-border);
  border-radius: var(--c-r-sm);
  background: var(--c-paper);
  color: var(--c-ink-700);
  font-size: var(--c-text-md);
  text-decoration: none;

  &:hover {
    border-color: var(--c-ink-400);
    background: var(--c-hover);
    color: var(--c-ink-900);
  }

  &:focus-visible {
    outline: 2px solid var(--c-brand-500);
    outline-offset: 2px;
  }
}

.design-section {
  display: grid;
  gap: var(--c-s5);

  &__heading {
    h2 {
      margin: 0;
      color: var(--c-ink-900);
      font-size: var(--c-text-xl);
      font-weight: 600;
    }

    p {
      margin: 5px 0 0;
      color: var(--c-ink-600);
      font-size: var(--c-text-md);
    }
  }
}

.swatch-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--c-s3);
}

.swatch {
  display: grid;
  min-height: 108px;
  padding: var(--c-s4);
  align-content: space-between;
  gap: var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-sm);

  span {
    font-size: var(--c-text-md);
    font-weight: 500;
  }

  code {
    font-family: var(--c-font-mono);
    font-size: var(--c-text-sm);
    opacity: 0.72;
  }

  &--paper {
    background: var(--c-paper);
    color: var(--c-ink-900);
  }

  &--frame {
    background: var(--c-frame);
    color: var(--c-ink-900);
  }

  &--ink {
    border-color: var(--c-ink-900);
    background: var(--c-ink-900);
    color: var(--c-paper);
  }

  &--brand {
    border-color: var(--c-brand-600);
    background: var(--c-brand-600);
    color: var(--c-on-brand);
  }
}

.component-preview {
  display: grid;
  padding: var(--c-s6);
  gap: var(--c-s5);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
}

.preview-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--c-s3);

  &--fields {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

.type-preview {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);

  > div {
    display: grid;
    min-height: 120px;
    padding: var(--c-s5);
    align-content: center;
    gap: var(--c-s2);
    border-right: 1px solid var(--c-line);
    border-bottom: 1px solid var(--c-line);

    &:nth-child(2n) {
      border-right: 0;
    }

    &:nth-last-child(-n + 2) {
      border-bottom: 0;
    }
  }

  span {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  strong {
    color: var(--c-ink-900);
    font-size: var(--c-text-2xl);
    font-weight: 600;
  }

  p {
    margin: 0;
    color: var(--c-ink-700);
    font-size: var(--c-text-lg);
  }

  code {
    color: var(--c-brand-700);
    font-family: var(--c-font-mono);
    font-size: var(--c-text-md);
  }
}

@media (max-width: 720px) {
  .swatch-grid,
  .type-preview,
  .preview-row--fields {
    grid-template-columns: 1fr;
  }

  .type-preview > div {
    border-right: 0;
  }

  .type-preview > div:nth-last-child(2) {
    border-bottom: 1px solid var(--c-line);
  }
}
</style>
