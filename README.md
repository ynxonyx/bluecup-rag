# 小蓝杯 RAG（BlueCup RAG）

> 一个快速搭建的最小 RAG 原型，支持二次开发。

上传 `.txt` / `.md` 文本 → 切分 → 向量化 → 写入 pgvector → 提问检索 → 拼接 Prompt → 流式返回答案和来源片段。前后台分离、对话记录持久化到 PostgreSQL，整体代码刻意保持轻量，适合快速跑通 RAG 全链路，并在此基础上按业务需要二次开发。

后端使用 Java 17 + JDK 内置 `HttpServer`，不依赖 Spring Boot / Spring AI / LangChain4j / ORM；前端使用 Vite + React 18 + 原生 `fetch`。

## 界面预览

### 前台对话

![前台对话：基于知识库检索作答并展示参考来源](docs/screenshots/chat.png)

前台对话页采用左右分栏布局：左侧沉淀历史会话，右侧以流式输出呈现回答。提问时会先检索知识库中的相关片段，回答下方标注命中的参考来源与片段数量，底部实时显示当前已收录的向量片段总数。

### 后台管理

![后台管理：上传文档并管理已向量化文件](docs/screenshots/admin.png)

后台管理页集中维护知识库文件：拖拽或选择 `.txt` / `.md` 文件即可完成切分、向量化与入库；下方列表展示每份文件的片段数、向量化时间与状态，并支持编辑内容后重新向量化，或删除文件及其对应的向量片段。

## 项目定位

**适合：**

- 快速在本地搭起一个能用的知识库问答原型
- 学习 RAG 完整链路（摄入、切分、向量化、检索、生成、会话记忆）
- 作为课程设计、毕设、内部 Demo 或业务项目的起点进行二次开发
- 希望代码结构简单、每层职责清晰、容易读懂和改造

**暂未覆盖（二开时按需补充）：**

- 仅支持 `.txt` / `.md`，未解析 PDF / Word / HTML
- 无用户鉴权、多租户、权限控制
- 无 HNSW 索引（默认顺序扫描，适合小数据量）
- 无并发限流、监控、部署编排
- 不是开箱即用的生产级系统，请结合业务补齐

## 功能特性

- 文本上传：支持 `.txt` / `.md`，按 `chunkSize=500`、`overlap=50` 做字符窗口切分
- 向量化与存储：调用 OpenAI 兼容 Embedding 接口，写入 PostgreSQL `chunks` 表（pgvector）
- 相似度检索：余弦距离 `<=>`，默认 `topK=5`、相似度阈值 `0.25`
- 检索增强问答：调用 OpenAI 兼容 Chat 接口，后端以 SSE 流式推送给前端，前端打字机式逐字输出
- 来源追溯：回答附带命中的原文片段及相似度
- 普通交流兜底：未命中知识库时由模型依据自身知识回答，`sources` 为空；命中资料时优先依据资料
- 前后台分离：
  - 后台管理（`#/admin`）：上传文件、查看已向量化文件记录、编辑文件名与内容并重新向量化、删除文件及向量片段
  - 前台对话（`#/chat`）：提问、查看答案与来源、左侧历史对话记录
- 对话记忆：会话与消息保存在 `conversations` / `messages` 表，同一会话提问时携带最近 10 条历史消息
- 文件记录：已向量化文件保存在 `documents` 表，同名文件重新上传会覆盖原有向量片段
- 跨域支持：后端已处理 CORS 预检

## 技术栈

| 模块 | 技术 |
| --- | --- |
| 后端 | Java 17、Maven、OkHttp 4.12、Jackson 2.17、PostgreSQL JDBC 42.7、JDK `com.sun.net.httpserver.HttpServer` |
| 前端 | Vite、React 18、原生 `fetch` |
| 数据库 | PostgreSQL + pgvector |

## 处理流程

```text
文档摄入：
filename + content -> TextSplitter 切分 -> Embedding API 向量化
                    -> 写入 chunks 表（向量）与 documents 表（文件记录）

问答检索：
question -> Embedding API 向量化 -> pgvector 余弦相似度检索（topK + 阈值）
         -> 拼接 Prompt（资料 + 最近对话历史） -> Chat API（SSE）
         -> 后端 SSE 转发给前端 -> 保存 messages -> 返回 answer 与 sources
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

`chunks`、`documents`、`conversations`、`messages` 表会在后端启动时自动创建（不建 HNSW 索引，顺序扫描）。

### 3. 配置后端

```bash
cd backend
cp config.properties.example config.properties
```

按自己的模型服务填写 `config.properties`：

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
rag.similarityThreshold=0.25
```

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

启动成功后输出：

```text
RAG backend listening on http://localhost:8080
```

### 5. 启动前端

```bash
cd frontend
npm install
npm run dev
```

浏览器打开 `http://localhost:5173`：

- 默认进入前台对话页：左侧是历史对话记录，右侧提问并查看流式回答与参考来源
- 点击左下角「后台管理 · 知识库文件」（或访问 `http://localhost:5173/#/admin`）进入后台，上传文件、查看/编辑/删除已向量化文件

## 二开指南

项目按「接口层 → 服务层 → 数据层」拆分，想改哪一层直接定位对应文件即可。

### 常见改动入口

| 想改什么 | 从哪里改 |
| --- | --- |
| 换对话模型 / Embedding 模型 | `backend/config.properties`；新增服务商可在 `ChatClient` / `EmbeddingClient` 中扩展 |
| 调整切分策略 | `util/TextSplitter.java`，当前为字符窗口切分，可替换为按段落、标题、Markdown 结构切分 |
| 调整检索参数 | `config.properties` 中 `rag.topK`、`rag.similarityThreshold` |
| 增加检索策略（混合检索、重排、元数据过滤） | `service/RetrievalService.java` 与 `repo/VectorRepository.java` |
| 调整 Prompt 与历史记忆 | `service/RagService.java`（Prompt 模板）、`api/QueryHandler.java`（`HISTORY_LIMIT` 历史条数） |
| 支持 PDF / Word 等文件 | 后台 `AdminPage.jsx` 选择文件 + `api/DocumentHandler.java` 接收内容，可引入 PDFBox / POI 在摄入前解析文本 |
| 文件记录与向量片段管理 | `repo/DocumentRepository.java`、`repo/VectorRepository.java` |
| 会话存储与记忆 | `repo/ConversationRepository.java`、`api/ConversationHandler.java` |
| 换前端 UI / 加登录鉴权 | `frontend/src/components/`、`frontend/src/api.js`、`frontend/src/App.jsx` |
| 新增后端接口 | 参考 `api/DocumentHandler.java` 新增 Handler，并在 `Main.java` 注册路由 |

### 扩展建议

- **更换模型服务**：`ChatClient` 与 `EmbeddingClient` 互相独立，均只依赖 OpenAI 兼容协议；特殊协议在 Client 内按 `apiStyle` 分支即可
- **更换向量库**：所有向量 SQL 集中在 `VectorRepository`，替换为其他向量数据库时保持 `SearchResult` 返回结构不变
- **数据量变大**：可在 `VectorRepository.initSchema()` 中补充 pgvector HNSW 索引，并评估维度与内存
- **生产化补齐**：鉴权、多租户、限流、对象存储、异步摄入队列、日志监控、Docker 编排等
- **修改表结构**：当前建表语句分散在各 Repository 的 `initSchema()` 中，改字段时同步调整即可
- **修改向量维度**：必须同时调整 `embedding.dimensions` 与模型输出维度；`chunks` 表非空时需手动迁移

## 项目结构

```text
bluecup-rag/
├── README.md
├── .gitignore
├── docs/
│   └── screenshots/            # README 界面截图（前台对话 / 后台管理）
├── backend/
│   ├── pom.xml
│   ├── config.properties.example   # 配置模板（config.properties 含密钥，不提交）
│   └── src/main/java/com/example/rag/
│       ├── Main.java               # 入口：初始化表结构、注册路由、启动服务
│       ├── Config.java             # 读取 config.properties
│       ├── HttpUtil.java           # JSON 响应、SSE 响应头、CORS、请求体读取
│       ├── api/
│       │   ├── DocumentHandler.java     # 文件上传、列表、详情、编辑、删除
│       │   ├── ConversationHandler.java # 会话列表、消息、删除
│       │   └── QueryHandler.java        # POST /api/v1/query（JSON / SSE 流式、保存对话）
│       ├── service/
│       │   ├── IngestService.java    # 切分 + 向量化 + 入库 / 编辑重向量化
│       │   ├── EmbeddingClient.java  # Embedding API 调用
│       │   ├── ChatClient.java       # Chat API 调用与 SSE 解析
│       │   ├── RetrievalService.java # 问题向量化 + 相似度检索
│       │   └── RagService.java       # 检索 + Prompt 拼接 + 流式生成
│       ├── repo/
│       │   ├── VectorRepository.java       # chunks 表、写入、向量检索 SQL
│       │   ├── DocumentRepository.java     # documents 表（文件记录与内容）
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
        ├── api.js                  # 后端接口封装（含 SSE 流式解析）
        ├── utils.js                # 时间格式化
        ├── styles.css              # 设计系统与响应式样式
        └── components/
            ├── AdminPage.jsx       # 后台：上传、文件记录、编辑弹窗、删除
            ├── ChatPage.jsx        # 前台：会话状态、流式输出与打字机效果
            ├── ConversationSidebar.jsx # 左侧历史对话列表
            ├── Chat.jsx            # 欢迎页、消息流、参考来源与输入框
            └── Icons.jsx           # 内联 SVG 图标与咖啡杯 Logo
```

## 接口说明

所有接口以 `http://localhost:8080` 为前缀，支持 `OPTIONS` 预检（返回 204），CORS 允许 `GET, POST, PUT, DELETE, OPTIONS` 与 `Content-Type`。

### 文件管理

| 方法与路径 | 说明 |
| --- | --- |
| `POST /api/v1/documents` | 上传文本并向量化。请求体 `{"filename": "demo.md", "content": "..."}`，返回 `filename`、`chunksCount`、`status` |
| `GET /api/v1/documents` | 已向量化文件列表，返回 `{"documents": [{"id", "filename", "chunksCount", "createdAt"}]}` |
| `GET /api/v1/documents/{id}` | 文件详情，额外返回 `content`（旧文件会从 `chunks` 自动还原内容） |
| `PUT /api/v1/documents/{id}` | 编辑文件名与内容：`{"filename": "new.md", "content": "..."}`，保存后重新切分并向量化；重名返回 400 |
| `DELETE /api/v1/documents/{id}` | 删除文件记录及其全部向量片段 |

### 提问

`POST /api/v1/query`

请求（`conversationId` 可选，不传会新建会话；`stream` 可选）：

```json
{ "question": "RAG 最小实现包括哪四步？", "conversationId": 1, "stream": false }
```

普通响应 200：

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

未命中知识库时（普通交流，由模型依据自身知识回答）：

```json
{ "conversationId": 1, "question": "你好", "answer": "你好！有什么可以帮你？", "sources": [] }
```

每次提问都会把用户问题与助手回答保存到 `messages` 表；同一会话继续提问时会带上最近 10 条历史消息作为上下文。

当请求体传入 `"stream": true` 时，接口以 `text/event-stream` 返回 SSE 事件：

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

# SSE 流式提问
curl -N -X POST http://localhost:8080/api/v1/query \
  -H "Content-Type: application/json" \
  -d '{"question":"RAG 最小实现包括哪四步？","stream":true}'

# 无关问题（走模型通用知识）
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
