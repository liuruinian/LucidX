import { isAxiosError } from 'axios';

export function passwordError(value: string) {
  if (!value.trim() || value.length < 8 || value.length > 64)
    return '请输入 8 至 64 个字符的密码，不能全为空格。';
  if (new TextEncoder().encode(value).length > 72) return '密码的 UTF-8 长度不能超过 72 字节。';
  return '';
}

export function userError(cause: unknown, fallback: string) {
  return cause instanceof Error && !isAxiosError(cause) ? cause.message : fallback;
}
