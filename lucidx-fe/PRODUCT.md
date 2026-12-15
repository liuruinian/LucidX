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

- 租户、用户、角色、资源四域使用真实后端 API。
- 字典域当前为前端本地演示，后端接口尚未实现。
- 雪花 ID 以字符串处理，避免 JavaScript 精度丢失。
- 前端权限只控制显示，唯一安全防线在后端。
- 所有组件与页面只使用语义设计令牌，不直接引用原子令牌。

## Brand Commitments

产品名为 LucidX。视觉方向由用户在本次会话中授权“综合运用前端 UI/UX 设计技能”自主决定；需保持企业级、克制、专业和高密度。

## Evidence on Hand

真实业务数据来自云端 Nacos、PostgreSQL 与 Redis Cluster；已有登录、动态路由、CRUD 与 Playwright E2E 链路。没有可使用的品牌图片、客户案例或营销素材，不应虚构。

## Product Principles

- 清晰优先于装饰，操作效率优先于视觉表演。
- 同一交互在全站保持同一形态、尺寸和反馈。
- 颜色承担状态、数据和主操作语义，不做无意义装饰。
- 空态、加载态、错误态和禁用态必须与正常状态一样完整。
- 支持键盘、响应式和 reduced-motion。
