# 个性化旅游系统

课程设计系统项目，包含后端接口与完整前端首页。

## 技术栈

- 后端：Spring Boot 3 + Java 17
- 前端：Vue 3 + Vite
- 数据：当前为内存种子数据，后续可替换为 MySQL + Redis

## 已实现模块

- 系统首页总览
- 景点推荐 Top-10
- 景点检索
- 路径规划：Dijkstra / A*
- 多目标启发式访问顺序
- 附近设施查询
- 室内导航示例
- 日记推荐、精确查找、全文检索、发布、编辑、删除
- 美食推荐与搜索
- 用户注册、登录、资料维护、用户列表
- 地图数据接口

## 数据规模

- 景点：200 个
- 设施：60 个
- 美食：40 个
- 日记：24 篇
- 路网节点：240 个
- 路网边：超过 200 条

## 启动

真实地图、地点搜索、美食 POI 和路线规划使用高德地图 API。启动后端前请配置：

```bash
set AMAP_WEB_SERVICE_KEY=你的高德Web服务Key
set AMAP_JS_API_KEY=你的高德JSAPIKey
set AMAP_SECURITY_JS_CODE=你的高德安全密钥
```

AI 日记使用本地 n8n 串联 DeepSeek 文案模型和 DashScope/Qwen 图片模型。请在 `backend/.env` 填写：

```bash
N8N_AI_DIARY_WEBHOOK_URL=http://localhost:5678/webhook/ai-diary
N8N_AI_DIARY_AUTH_TOKEN=
DEEPSEEK_API_KEY=你的DeepSeek API Key
DASHSCOPE_API_KEY=你的阿里云百炼 DashScope API Key
```

### 后端

```bash
cd backend
mvn spring-boot:run
```

### 本地 n8n

```bash
cd backend/n8n
npm install
npm run import:ai-diary
npm run dev
```

打开 `http://localhost:5678`，激活 `AI Diary - DeepSeek Copy + Qwen Images` 工作流。

### 前端

```bash
cd frontend
npm install
npm run dev
```

前端默认地址：`http://localhost:5173`

后端默认地址：`http://localhost:8080`
