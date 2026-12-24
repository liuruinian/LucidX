import { enableAutoUnmount, mount } from '@vue/test-utils';
import { SelectRoot } from 'reka-ui';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { nextTick } from 'vue';
import LxButton from './LxButton.vue';
import LxDatePicker from './LxDatePicker.vue';
import LxDialog from './LxDialog.vue';
import LxDrawer from './LxDrawer.vue';
import LxInput from './LxInput.vue';
import LxInputNumber from './LxInputNumber.vue';
import LxSelect from './LxSelect.vue';
import LxSwitch from './LxSwitch.vue';

enableAutoUnmount(afterEach);

beforeAll(() => {
  vi.stubGlobal(
    'ResizeObserver',
    vi.fn(() => ({
      observe: vi.fn(),
      unobserve: vi.fn(),
      disconnect: vi.fn(),
    })),
  );
  Element.prototype.scrollIntoView = vi.fn();
});

describe('LxButton', () => {
  it('renders its slot and semantic variant', () => {
    const wrapper = mount(LxButton, {
      props: { variant: 'primary' },
      slots: { default: '保存' },
    });

    expect(wrapper.text()).toBe('保存');
    expect(wrapper.classes()).toContain('lx-button--primary');
  });

  it('disables the native button while loading', () => {
    const wrapper = mount(LxButton, {
      props: { loading: true },
      slots: { default: '提交' },
    });
    const button = wrapper.get('button');

    expect(button.attributes('disabled')).toBeDefined();
    expect(button.attributes('aria-busy')).toBe('true');
    expect(wrapper.find('.lx-button__progress').exists()).toBe(true);
    expect(wrapper.text()).toContain('提交');
  });

  it('announces loading through a static live status without changing the button name', () => {
    const wrapper = mount(LxButton, {
      attachTo: document.body,
      props: { loading: true },
      slots: { default: '提交' },
    });

    expect(wrapper.get('button').text()).toBe('提交');
    const status = document.querySelector('.lx-button__status');
    expect(status?.getAttribute('role')).toBe('status');
    expect(status?.getAttribute('aria-live')).toBe('polite');
    expect(status?.textContent).toBe('正在处理');
  });
});

describe('LxInput', () => {
  it('updates the model and clears the value', async () => {
    const wrapper = mount(LxInput, {
      props: { modelValue: 'abc', clearable: true },
    });
    const input = wrapper.get('input');

    await input.setValue('xyz');
    expect(wrapper.emitted('update:modelValue')).toEqual([['xyz']]);

    await wrapper.get('[aria-label="清空输入"]').trigger('click');
    expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual(['']);
  });

  it('toggles password visibility', async () => {
    const wrapper = mount(LxInput, {
      props: { modelValue: 'secret', type: 'password' },
    });
    const input = wrapper.get('input');

    expect(input.attributes('type')).toBe('password');
    await wrapper.get('[aria-label="显示密码"]').trigger('click');
    expect(input.attributes('type')).toBe('text');
  });
});

describe('LxInputNumber', () => {
  it('emits numbers, null for empty input, and clamps on change', async () => {
    const wrapper = mount(LxInputNumber, {
      props: { modelValue: 5, min: 0, max: 10 },
    });
    const input = wrapper.get('input');

    await input.setValue('12');
    expect(wrapper.emitted('update:modelValue')?.[0]).toEqual([12]);

    await input.trigger('change');
    expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual([10]);
    expect((input.element as HTMLInputElement).value).toBe('10');

    await input.setValue('');
    await input.trigger('change');
    expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual([null]);
  });
});

describe('LxSelect', () => {
  it('maps empty values through a sentinel and updates the model', async () => {
    const wrapper = mount(LxSelect, {
      props: {
        modelValue: '',
        options: [
          { value: '', label: '全部' },
          { value: 'a', label: '选项 A' },
        ],
      },
      attachTo: document.body,
    });
    const root = wrapper.findComponent(SelectRoot);

    expect(root.props('modelValue')).toBe('__lx_empty__');
    expect(wrapper.get('[role="combobox"]').text()).toContain('全部');

    root.vm.$emit('update:modelValue', 'a');
    await nextTick();

    expect(wrapper.emitted('update:modelValue')).toEqual([['a']]);
  });
});

describe('LxDialog', () => {
  it('renders title, body and footer, then emits close', async () => {
    const wrapper = mount(LxDialog, {
      props: { open: true, title: '编辑用户', description: '维护用户基础资料' },
      slots: { default: '表单内容', footer: '操作按钮' },
      attachTo: document.body,
    });
    await nextTick();

    expect(document.body.textContent).toContain('编辑用户');
    expect(document.body.textContent).toContain('表单内容');
    expect(document.body.textContent).toContain('操作按钮');

    const close = document.body.querySelector('[aria-label="关闭窗口"]') as HTMLButtonElement;
    close.click();
    await nextTick();

    expect(wrapper.emitted('update:open')).toEqual([[false]]);
  });
});

describe('LxDrawer', () => {
  it('uses the right-side dialog surface', async () => {
    mount(LxDrawer, {
      props: { open: true, title: '租户详情' },
      slots: { default: '详情内容' },
      attachTo: document.body,
    });
    await nextTick();

    expect(document.body.querySelector('.lx-dialog--right')).not.toBeNull();
    expect(document.body.textContent).toContain('租户详情');
    expect(document.body.textContent).toContain('详情内容');
  });
});

describe('LxSwitch', () => {
  it('emits the checked value from the accessible switch', async () => {
    const wrapper = mount(LxSwitch, {
      props: { label: '启用租户', modelValue: false },
    });
    const toggle = wrapper.get('[role="switch"]');

    expect(toggle.attributes('aria-checked')).toBe('false');
    await toggle.trigger('click');
    expect(wrapper.emitted('update:modelValue')).toEqual([[true]]);
  });
});

describe('LxDatePicker', () => {
  it('updates and clears an ISO date string', async () => {
    const wrapper = mount(LxDatePicker, {
      props: { modelValue: '2026-12-15', clearable: true },
    });
    const input = wrapper.get('input');

    expect((input.element as HTMLInputElement).value).toBe('2026-12-15');
    await input.setValue('2026-12-16');
    expect(wrapper.emitted('update:modelValue')).toEqual([['2026-12-16']]);

    await wrapper.get('[aria-label="清空日期"]').trigger('click');
    expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual(['']);
  });
});
