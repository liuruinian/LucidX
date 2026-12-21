export function saveAttachment(blob: Blob, name: string) {
  const href = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  try {
    anchor.href = href;
    anchor.download = name;
    document.body.append(anchor);
    anchor.click();
  } finally {
    anchor.remove();
    // 让浏览器先接管下载，下一轮事件循环再释放引用。
    window.setTimeout(() => URL.revokeObjectURL(href), 0);
  }
}
