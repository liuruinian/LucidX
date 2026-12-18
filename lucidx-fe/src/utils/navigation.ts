/** 跳转浏览器到受信任的外部地址；独立封装便于登录页测试替换。 */
export function assignLocation(url: string) {
  window.location.assign(url);
}
