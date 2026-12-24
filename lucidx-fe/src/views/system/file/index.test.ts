import { createPinia } from 'pinia';
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import { deleteFile, downloadFile, getFile, getFiles, previewFile, uploadFile } from '@/api/saas';
import LxSelect from '@/components/ui/LxSelect.vue';
import { vPerm } from '@/directives/permission';
import { useAuthStore } from '@/stores/auth';
import type { StoredFile } from '@/types/saas';
import FileView from './index.vue';

vi.mock('@/api/saas', () => ({
  deleteFile: vi.fn(),
  downloadFile: vi.fn(),
  getFile: vi.fn(),
  getFiles: vi.fn(),
  previewFile: vi.fn(),
  uploadFile: vi.fn(),
}));

enableAutoUnmount(afterEach);

const file: StoredFile = {
  id: '42',
  fileName: 'sample.txt',
  mediaType: 'text/plain',
  byteSize: '4',
  sha256: 'a'.repeat(64),
};

beforeAll(() => {
  vi.stubGlobal(
    'ResizeObserver',
    vi.fn(() => ({ observe: vi.fn(), unobserve: vi.fn(), disconnect: vi.fn() })),
  );
  Element.prototype.scrollIntoView = vi.fn();
  URL.createObjectURL = vi.fn(() => 'blob:preview');
  URL.revokeObjectURL = vi.fn();
});

function button(label: string, root: ParentNode = document.body) {
  return [...root.querySelectorAll<HTMLButtonElement>('button')].find(
    (item) => item.textContent?.trim() === label,
  );
}

function dialog() {
  return document.body.querySelector<HTMLElement>('[role="dialog"]');
}

function select(wrapper: Awaited<ReturnType<typeof mountView>>, label: string) {
  return wrapper
    .findAllComponents(LxSelect)
    .find((component) => component.props('label') === label);
}

async function mountView(query = '') {
  const pinia = createPinia();
  useAuthStore(pinia).profile = {
    userId: '1',
    username: 'admin',
    tenantId: '1',
    tenantCode: 'platform',
    isolation: 'ROW',
    permissions: ['*'],
    roles: ['ROLE_ADMIN'],
    sessionVersion: '0',
  };
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/system/file', component: FileView }],
  });
  await router.push(`/system/file${query}`);
  await router.isReady();
  const wrapper = mount(FileView, {
    attachTo: document.body,
    global: { plugins: [pinia, router], directives: { perm: vPerm } },
  });
  await flushPromises();
  return wrapper;
}

beforeEach(() => {
  document.body.innerHTML = '';
  vi.resetAllMocks();
  vi.mocked(getFiles).mockResolvedValue({ records: [file], total: '1' });
  vi.mocked(getFile).mockResolvedValue(file);
  vi.mocked(previewFile).mockResolvedValue(new Blob(['safe'], { type: 'text/plain' }));
  vi.mocked(uploadFile).mockResolvedValue(file);
  vi.mocked(downloadFile).mockResolvedValue(new Blob(['safe']));
  vi.mocked(deleteFile).mockResolvedValue(undefined);
});

describe('文件管理', () => {
  it('从 URL 恢复关键字和类型筛选并提交已清理的条件', async () => {
    const wrapper = await mountView('?file_keyword=sample&file_mediaType=text%2Fplain');

    expect(wrapper.get('input[aria-label="文件关键字"]').element).toHaveProperty('value', 'sample');
    expect(vi.mocked(getFiles).mock.calls.at(-1)?.[0]).toMatchObject({
      pageNum: 1,
      filters: { keyword: 'sample', mediaType: 'text/plain' },
    });

    await wrapper.get('input[aria-label="文件关键字"]').setValue(' report ');
    await select(wrapper, '文件类型')?.vm.$emit('update:modelValue', 'image/png');
    button('查询')?.click();
    await flushPromises();

    expect(vi.mocked(getFiles).mock.calls.at(-1)?.[0]).toMatchObject({
      pageNum: 1,
      filters: { keyword: 'report', mediaType: 'image/png' },
    });
  });

  it('详情只展示元数据，文本预览按纯文本渲染并可关闭', async () => {
    const wrapper = await mountView();

    button('详情')?.click();
    await flushPromises();
    expect(getFile).toHaveBeenCalledWith(file.id);
    expect(dialog()?.textContent).toContain(file.fileName);
    expect(dialog()?.textContent).toContain(file.sha256);
    expect(dialog()?.textContent).not.toContain('object_key');
    button('关闭', dialog()!)?.click();
    await flushPromises();

    vi.mocked(previewFile).mockResolvedValue(
      new Blob(['<script>alert(1)</script>'], { type: 'text/plain' }),
    );
    button('预览')?.click();
    await flushPromises();
    expect(previewFile).toHaveBeenCalledWith(file.id);
    expect(dialog()?.textContent).toContain('<script>alert(1)</script>');
    expect(dialog()?.querySelector('script')).toBeNull();
    expect(dialog()?.querySelector('img')).toBeNull();
    button('关闭', dialog()!)?.click();
    await flushPromises();
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:preview');
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
  });

  it('上传展示进度、支持取消，并沿用内存中的文件重试', async () => {
    let finish!: (value: StoredFile) => void;
    let fail!: (reason: unknown) => void;
    let options: Parameters<typeof uploadFile>[1];
    vi.mocked(uploadFile)
      .mockImplementationOnce((_file, config) => {
        options = config;
        config?.onProgress?.(45);
        return new Promise<StoredFile>((resolve, reject) => {
          finish = resolve;
          fail = reject;
        });
      })
      .mockResolvedValueOnce(file);
    const wrapper = await mountView();
    const input = wrapper.get<HTMLInputElement>('input[aria-label="选择文件"]');
    const selected = new File(['safe'], 'sample.txt', { type: 'text/plain' });
    Object.defineProperty(input.element, 'files', { value: [selected], configurable: true });
    await input.trigger('change');
    await flushPromises();

    expect(wrapper.text()).toContain('45%');
    button('取消上传')?.click();
    await flushPromises();
    expect(options?.signal?.aborted).toBe(true);
    fail(new DOMException('Aborted', 'AbortError'));
    await flushPromises();
    expect(wrapper.text()).toContain('上传已取消');

    button('重试上传')?.click();
    await flushPromises();
    expect(uploadFile).toHaveBeenNthCalledWith(2, selected, expect.any(Object));
    finish(file);
    await flushPromises();
    expect(wrapper.text()).not.toContain('重试上传');
  });
});
