/**
 * 适配层：HTTP 入口（Controller、请求/响应模型、参数校验、Feign 内部接口实现）。
 *
 * <p>依赖方向（ArchUnit {@code LAYERING} 强制）：adapter → app → domain ← infrastructure。
 * 适配层只能调用应用服务，不允许直接碰 Mapper 或领域实体之外的东西——
 * 一旦允许，Controller 里就会长出业务规则，换一个入口（定时任务、消息）就要抄一遍。</p>
 */
package com.lucidx.system.adapter;
