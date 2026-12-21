# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Stack

Vue 3.5 + TypeScript 6 + Vite 8 + Pinia 3 + Vue Router 5 + SCSS + Reka UI + TanStack Table + Axios + Playwright.

## Users

平台管理员与企业租户管理员，在浏览器中高频完成租户、用户、角色、资源和字典管理。

## Product Purpose

LucidX 是快速开发型 SaaS 多租户微服务平台的基础框架。前端管理后台用于维护平台身份、权限与资源，最终支撑业务域的快速生成与交付。

## Positioning

以多租户行级隔离、企业权限池、角色授权和 JWT 动态导航为核心机制，提供可复用、可审计、可持续扩展的企业级管理界面。

## Operating Context

用户主要在桌面浏览器中长期工作，需要高信息密度、清晰层级、稳定交互和可预测的键盘操作。界面同时支持浅色与深色主题。

## Capabilities and Constraints

- 租户、组织、部门、岗位、用户、角色、资源、产品包、API-Key、审计和字典管理使用真实 API。
- 字典支持类型、字典项、批量启停与导入导出，浏览器端已有 Playwright 用例。
- 业务调用通过 `/bff/api` 发送，会话使用 HttpOnly Cookie，写入带 CSRF。OIDC 入口按租户配置启用。
- 雪花 ID 以字符串处理，避免 JavaScript 精度丢失。
- 前端权限只控制显示，唯一安全防线在后端。
- 所有组件与页面只使用语义设计令牌，不直接引用原子令牌。

## Brand Commitments

产品名为 LucidX。管理界面保持克制、专业和高密度。

## Evidence on Hand

数据来自 System 与 PostgreSQL，Nacos 管理服务配置与发现，Redis 维护会话。Playwright 的 UI 夹具与真实服务测试分开运行。没有可使用的品牌图片、客户案例或营销素材，不应虚构。

## Product Principles

- 清晰优先于装饰，操作效率优先于视觉表演。
- 同一交互在全站保持同一形态、尺寸和反馈。
- 颜色承担状态、数据和主操作语义，不做无意义装饰。
- 空态、加载态、错误态和禁用态必须与正常状态一样完整。
- 支持键盘、响应式和 reduced-motion。
