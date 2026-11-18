# Astra PM · 前端（Vue 3 + TS + Vite）

AI 原生项目管理系统 Astra PM 的 B/S 前端。

## 技术栈

- Vue 3.5 + TypeScript + Vite 6
- Pinia（状态）+ Vue Router 4（路由守卫）
- antdv-next + @antdv-next/icons（纯 ESM，全局注册）
- axios（统一响应包解包、Bearer / X-Workspace-Id 注入）
- echarts（按需注册）+ dayjs

## 本地开发

```bash
npm install
npm run dev          # http://127.0.0.1:5173，/api 代理到 http://127.0.0.1:8080
npm run build        # vue-tsc -b && vite build
npm run preview
```

演示账号：`admin@astra.dev` / `admin123`（数据由后端种子脚本提供）。

## 目录约定

```
src/api/         axios 实例 + 按领域拆分的接口封装
src/stores/      auth（会话）与 workspace（当前工作区）
src/router/      路由表 + 未登录守卫
src/layouts/     MainLayout：深色侧边栏 + 顶部工作区/搜索/通知/用户
src/views/       登录、工作台、项目列表、统一占位页
src/components/  ProjectCard、EChart
src/styles/      全局变量、滚动条、看板列样式
```

## 已实现范围（本期）

- 登录 / 注册（同页切换，左侧品牌区）
- 工作台：`GET /dashboard/overview`，接口不可用时降级为项目列表统计
- 项目列表：分页 / 关键词 / 状态筛选 + 新建项目弹窗
- 其余模块路由已预留，统一指向 `PlaceholderView`；`/projects/:id` 为下一期任务看板入口
