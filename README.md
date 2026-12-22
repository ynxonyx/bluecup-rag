# 小蓝杯 RAG（BlueCup RAG）

一个可在本地跑通的最小 RAG（Retrieval-Augmented Generation）项目：上传文本 → 切分 → 向量化 → 写入 pgvector → 提问检索 → 拼接 Prompt → 调用对话模型 → 返回答案和来源片段。

后端使用 Java 17 + JDK 内置 `HttpServer`，不依赖 Spring Boot / Spring AI / LangChain4j；前端使用 Vite + React 18 + 原生 `fetch`。

## 功能特性

- 文本内容上传：支持 `.txt` / `.md` 文本，按 `chunkSize=500`、`overlap=50` 做字符窗口切分
- 向量化与存储：调用 OpenAI 兼容的 Embedding 接口，写入 PostgreSQL `chunks` 表（pgvector）
- 相似度检索：余弦距离 `<=>`，默认 `topK=5`、相似度阈值 `0.7`
- 检索增强问答：调用 OpenAI 兼容的 Chat 接口（`stream=true`），后端解析 SSE 并通过 SSE 流式推送给前端，前端以打字机效果逐字输出
- 来源追溯：返回答案同时附带命中的原文片段及相似度
- 普通交流兜底：未检索到相关知识库片段时，交由模型依据自身能力回答，`sources` 为空；命中资料时优先依据资料，并可结合通用知识补充
- 跨域支持：后端已处理 CORS 预检，前端可直接访问
- 前后台分离：后台管理页（`#/admin`）负责上传文件与查看已向量化文件记录；前台对话页（`#/chat`）负责提问与查看会话
- 对话记忆：会话与消息保存在 PostgreSQL 的 `conversations` / `messages` 表，左侧展示历史会话，可切换、删除；同一会话提问时会带上最近 10 条历史消息
- 文件记录：已向量化文件保存在 `documents` 表，同名文件重新上传会覆盖原有向量片段
- 文件管理：后台支持编辑已向量化文件的文件名与内容（保存后重新切分并向量化），也支持删除文件及其向量片段

## 技术栈

| 模块 | 技术 |
| --- | --- |
| 后端 | Java 17、Maven、OkHttp 4.12、Jackson 2.17、PostgreSQL JDBC 42.7、JDK `com.sun.net.httpserver.HttpServer` |
| 前端 | Vite、React 18、原生 `fetch` |
| 数据库 | PostgreSQL + pgvector |

## 处理流程

```text
文档摄入：
filename + content -> TextSplitter 切分 -> Embedding API 向量化 -> 写入 chunks 表

问答检索：
question -> Embedding API 向量化 -> pgvector 余弦相似度检索（topK + 阈值）
         -> 拼接 Prompt -> Chat API（SSE）累积答案 -> 返回 answer 与 sources
```

## 项目结构

```text
bluecup-rag/
├── README.md
├── .gitignore
├── backend/
│   ├── pom.xml
│   ├── config.properties.example   # 配置模板（config.properties 含密钥，不提交）
│   └── src/main/java/com/example/rag/
│       ├── Main.java               # 入口：初始化表结构、注册路由、启动服务
│       ├── Config.java             # 读取 config.properties
│       ├── HttpUtil.java           # JSON 响应、CORS、请求体读取
│       ├── api/
│       │   ├── DocumentHandler.java     # GET/POST /api/v1/documents
│       │   ├── ConversationHandler.java # 会话列表、消息、删除
│       │   └── QueryHandler.java        # POST /api/v1/query（保存对话）
│       ├── service/
│       │   ├── IngestService.java    # 切分 + 向量化 + 入库
│       │   ├── EmbeddingClient.java  # Embedding API 调用
│       │   ├── ChatClient.java       # Chat API 调用与 SSE 解析
│       │   ├── RetrievalService.java # 问题向量化 + 相似度检索
│       │   └── RagService.java       # 检索 + Prompt 拼接 + 生成
│       ├── repo/
│       │   ├── VectorRepository.java       # chunks 表、写入、向量检索 SQL
│       │   ├── DocumentRepository.java     # documents 表（已向量化文件记录）
│       │   └── ConversationRepository.java # conversations / messages 表
│       └── util/
│           ├── TextSplitter.java
│           └── VectorUtils.java
└── frontend/
    ├── package.json
    ├── vite.config.js
    ├── index.html
    └── src/
        ├── main.jsx
        ├── App.jsx                 # 按 hash 切换前台对话 / 后台管理
        ├── api.js                  # 后端接口封装
        ├── utils.js                # 时间格式化
        ├── styles.css              # 瑞幸蓝主色设计系统与响应式样式
        └── components/
            ├── AdminPage.jsx       # 后台：文件上传与已向量化文件记录
            ├── ChatPage.jsx        # 前台：会话与消息状态管理
            ├── ConversationSidebar.jsx # 左侧历史对话列表
            ├── Chat.jsx            # 欢迎页、消息流、参考来源与输入框
            └── Icons.jsx           # 内联 SVG 图标与咖啡杯 Logo
```

## 快速开始

### 1. 前置环境

- JDK 17
- Maven 3.9+
- Node.js 20+
- Docker Desktop

### 2. 启动 PostgreSQL + pgvector

```bash
docker run -d --name rag-pgvector -p 5432:5432 \
  -e POSTGRES_PASSWORD=ragpass \
  -e POSTGRES_DB=ragdb \
  pgvector/pgvector:pg16

docker exec -it rag-pgvector psql -U postgres -d ragdb \
  -c "CREATE EXTENSION IF NOT EXISTS vector;"
```

`chunks` 表和索引会在后端启动时自动创建（不建 HNSW 索引，顺序扫描）。

### 3. 配置后端

复制模板并填写自己的服务配置：

```bash
cd backend
cp config.properties.example config.properties
```

```properties
server.port=8080

pg.url=jdbc:postgresql://localhost:5432/ragdb
pg.user=postgres
pg.password=ragpass

# 对话模型（OpenAI 兼容接口，baseUrl 需包含 /v1 或 /api/v3 等前缀）
openai.baseUrl=https://api.openai.com/v1
openai.apiKey=sk-xxxxxxxxxxxxxxxx
chat.model=gpt-4o-mini

# 向量模型；embedding.baseUrl / embedding.apiKey 留空时复用 openai.*
embedding.baseUrl=https://api.siliconflow.cn/v1
embedding.apiKey=sk-xxxxxxxxxxxxxxxx
embedding.model=BAAI/bge-m3
embedding.dimensions=1024
# openai（默认，POST /embeddings）或 ark-multimodal（POST /embeddings/multimodal）
embedding.apiStyle=openai

rag.chunkSize=500
rag.chunkOverlap=50
rag.topK=5
rag.similarityThreshold=0.7
```

配置项说明：

| 配置项 | 说明 |
| --- | --- |
| `server.port` | 后端监听端口，默认 8080 |
| `pg.url` / `pg.user` / `pg.password` | PostgreSQL 连接信息 |
| `openai.baseUrl` / `openai.apiKey` | 对话接口地址与密钥 |
| `embedding.baseUrl` / `embedding.apiKey` | 可选，向量服务与对话服务不同时配置 |
| `embedding.apiStyle` | `openai`（标准 `/embeddings`）或 `ark-multimodal`（火山方舟多模态向量接口，文本输入） |
| `embedding.model` | 向量模型名 |
| `embedding.dimensions` | 向量维度，必须与模型实际输出维度、数据库 `vector(n)` 一致 |
| `chat.model` | 对话模型名 |
| `rag.chunkSize` / `rag.chunkOverlap` | 切分窗口与重叠字符数，`overlap` 必须小于 `chunkSize` |
| `rag.topK` / `rag.similarityThreshold` | 检索条数上限与相似度阈值 |

> `config.properties` 已加入 `.gitignore`，请勿提交真实 API Key。

### 4. 启动后端

```bash
cd backend
mvn clean package
java -jar target/bluecup-rag-backend-1.0.0.jar
```

启动成功后日志会输出：

```text
RAG backend listening on http://localhost:8080
```

### 5. 启动前端

```bash
cd frontend
npm install
npm run dev
```

浏览器打开 `http://localhost:5173`，默认进入前台对话页：左侧是历史对话记录，右侧提问并查看答案与参考来源。点击左下角「后台管理 · 知识库文件」（或访问 `http://localhost:5173/#/admin`）进入后台，上传 `.txt` / `.md` 文件并查看已向量化文件记录。

## 接口说明

### 上传文本并摄入

`POST /api/v1/documents`

请求：

```json
{
  "filename": "demo.md",
  "content": "RAG 的最小实现包括文档切分、向量化、检索和生成四步。"
}
```

响应 200：

```json
{
  "filename": "demo.md",
  "chunksCount": 1,
  "status": "ok"
}
```

`filename`、`content` 必填且非空，非法参数返回 400 与 `{"error": "..."}`。

### 查询已向量化文件

`GET /api/v1/documents`

响应 200：

```json
{
  "documents": [
    {
      "id": 1,
      "filename": "demo.md",
      "chunksCount": 1,
      "createdAt": "2026-12-22T08:00:00Z"
    }
  ]
}
```

### 查看、编辑与删除已向量化文件

- `GET /api/v1/documents/{id}`：获取文件详情（包含 `filename`、`content`、`chunksCount`、`createdAt`）
- `PUT /api/v1/documents/{id}`：请求体 `{"filename": "new.md", "content": "新的内容"}`，保存后重新切分、向量化并更新记录；重名返回 400
- `DELETE /api/v1/documents/{id}`：删除文件记录及其在 `chunks` 表中的全部向量片段

### 提问

`POST /api/v1/query`

请求（`conversationId` 可选，不传会新建会话）：

```json
{ "question": "RAG 最小实现包括哪四步？", "conversationId": 1 }
```

响应 200：

```json
{
  "conversationId": 1,
  "question": "RAG 最小实现包括哪四步？",
  "answer": "包括文档切分、向量化、检索和生成四步。",
  "sources": [
    {
      "source": "demo.md",
      "chunkIndex": 0,
      "content": "RAG 的最小实现包括文档切分、向量化、检索和生成四步。",
      "similarity": 0.81
    }
  ]
}
```

无检索命中时（普通交流，由模型依据自身知识回答）：

```json
{ "conversationId": 1, "question": "你好", "answer": "你好！有什么可以帮你？", "sources": [] }
```

每次提问都会把用户问题与助手回答保存到 `messages` 表；同一会话继续提问时会带上最近 10 条历史消息作为上下文。

请求体传入 `"stream": true` 时，接口以 `text/event-stream` 返回 SSE 事件：

```text
data: {"type":"meta","conversationId":1}
data: {"type":"delta","content":"包括"}
data: {"type":"delta","content":"文档切分"}
data: {"type":"done","conversationId":1,"question":"...","answer":"...","sources":[...]}
```

流式过程中若发生错误会返回 `{"type":"error","error":"..."}`。

### 会话记录

- `GET /api/v1/conversations`：会话列表，按最近更新时间倒序，返回 `{"conversations": [...]}`
- `GET /api/v1/conversations/{id}/messages`：某个会话的全部消息，返回 `{"conversationId": 1, "messages": [...]}`
- `DELETE /api/v1/conversations/{id}`：删除会话及其消息

### CORS

所有接口均支持 `OPTIONS` 预检（返回 204），并返回：

- `Access-Control-Allow-Origin: *`
- `Access-Control-Allow-Methods: GET, POST, PUT, DELETE, OPTIONS`
- `Access-Control-Allow-Headers: Content-Type`

## 验证示例

```bash
# 上传
curl -X POST http://localhost:8080/api/v1/documents \
  -H "Content-Type: application/json" \
  -d '{"filename":"demo.md","content":"RAG 的最小实现包括文档切分、向量化、检索和生成四步。"}'

# 提问
curl -X POST http://localhost:8080/api/v1/query \
  -H "Content-Type: application/json" \
  -d '{"question":"RAG 最小实现包括哪四步？"}'

# 无关问题
curl -X POST http://localhost:8080/api/v1/query \
  -H "Content-Type: application/json" \
  -d '{"question":"火星基地的氧气循环系统是什么？"}'

# 检查入库数据
docker exec rag-pgvector psql -U postgres -d ragdb \
  -c "SELECT id, source, chunk_index, length(content), vector_dims(embedding) FROM chunks;"
```

## 常见问题

| 现象 | 排查方向 |
| --- | --- |
| `type "vector" does not exist` | 是否执行了 `CREATE EXTENSION vector;`，数据库是否连对 |
| 写入或查询维度不匹配 | `embedding.dimensions`、模型输出维度、表 `vector(n)` 是否一致 |
| 查询总是无结果 | `rag.similarityThreshold` 是否过高，Embedding 模型是否更换 |
| 上游报 401/403/404 | `baseUrl`、`apiKey`、模型名是否正确，模型是否已开通 |
| SSE 提前结束或解析不到内容 | 上游是否返回 `data:` 行及 `choices[0].delta.content` |
| 前端请求被拦截 | 后端是否正常启动，CORS 预检是否返回 204 |
