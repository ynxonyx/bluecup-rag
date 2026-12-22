# Mini RAG

一个可在本地跑通的最小 RAG（Retrieval-Augmented Generation）项目：上传文本 → 切分 → 向量化 → 写入 pgvector → 提问检索 → 拼接 Prompt → 调用对话模型 → 返回答案和来源片段。

后端使用 Java 17 + JDK 内置 `HttpServer`，不依赖 Spring Boot / Spring AI / LangChain4j；前端使用 Vite + React 18 + 原生 `fetch`。

## 功能特性

- 文本内容上传：支持 `.txt` / `.md` 文本，按 `chunkSize=500`、`overlap=50` 做字符窗口切分
- 向量化与存储：调用 OpenAI 兼容的 Embedding 接口，写入 PostgreSQL `chunks` 表（pgvector）
- 相似度检索：余弦距离 `<=>`，默认 `topK=5`、相似度阈值 `0.7`
- 检索增强问答：调用 OpenAI 兼容的 Chat 接口（`stream=true`），后端解析 SSE 并累积完整答案
- 来源追溯：返回答案同时附带命中的原文片段及相似度
- 无命中兜底：未检索到相关资料时直接返回「根据现有资料无法回答」，不调用模型编造
- 跨域支持：后端已处理 CORS 预检，前端可直接访问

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
mini-rag/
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
│       │   ├── DocumentHandler.java  # POST /api/v1/documents
│       │   └── QueryHandler.java     # POST /api/v1/query
│       ├── service/
│       │   ├── IngestService.java    # 切分 + 向量化 + 入库
│       │   ├── EmbeddingClient.java  # Embedding API 调用
│       │   ├── ChatClient.java       # Chat API 调用与 SSE 解析
│       │   ├── RetrievalService.java # 问题向量化 + 相似度检索
│       │   └── RagService.java       # 检索 + Prompt 拼接 + 生成
│       ├── repo/
│       │   └── VectorRepository.java # 建表、写入、向量检索 SQL
│       └── util/
│           ├── TextSplitter.java
│           └── VectorUtils.java
└── frontend/
    ├── package.json
    ├── vite.config.js
    ├── index.html
    └── src/
        ├── main.jsx
        ├── App.jsx                 # 上传区块 + 提问区块
        ├── api.js                  # 后端接口封装
        └── styles.css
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
java -jar target/rag-backend-1.0.0.jar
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

浏览器打开 `http://localhost:5173`：选择 `.txt` / `.md` 文件上传并查看切分块数，输入问题查看答案与来源片段。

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

### 提问

`POST /api/v1/query`

请求：

```json
{ "question": "RAG 最小实现包括哪四步？" }
```

响应 200：

```json
{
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

无检索命中时：

```json
{ "question": "...", "answer": "根据现有资料无法回答", "sources": [] }
```

### CORS

两个接口均支持 `OPTIONS` 预检（返回 204），并返回：

- `Access-Control-Allow-Origin: *`
- `Access-Control-Allow-Methods: POST, OPTIONS`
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
