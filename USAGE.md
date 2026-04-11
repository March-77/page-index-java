# PageIndex Java 使用文档

## 1. 定位

`pageindexjava` 是一个纯 Java 的结构化召回库，用来把长文档切成可解释的章节索引，再返回 `topK` 候选结果。

它适合放在召回层，和 BM25、Dense 等通道一起产出候选，最后再统一做 rerank 或交给模型。

它不会：

- 调用任何 AI 模型
- 请求外部 API
- 依赖向量数据库
- 生成最终答案

## 2. 引入方式

### Maven

先在本地安装：

```bash
mvn install
```

然后在目标项目里加入依赖：

```xml
<dependency>
    <groupId>ai.vectify</groupId>
    <artifactId>pageindexjava</artifactId>
    <version>1.0-SNAPSHOT</version>
</dependency>
```

### Gradle

```gradle
implementation "ai.vectify:pageindexjava:1.0-SNAPSHOT"
```

## 3. 核心对象

### `PageIndexBuilder`

负责把原始文档构建为 `PageIndex`。

```java
PageIndexBuilder builder = new PageIndexBuilder();
PageIndex index = builder.build("doc-001", documentText);
```

输入：

- `documentId`：业务侧文档 ID
- `documentText`：原始全文

输出：

- `PageIndex`：包含 TOC 树和扁平 section 列表

### `PageIndexRetriever`

负责按查询返回候选 section。

```java
PageIndexRetriever retriever = new PageIndexRetriever();
List<RetrievalCandidate> candidates = retriever.retrieve("commercial real estate risks", index, 5);
```

输入：

- `query`：查询文本
- `index`：预先构建好的 `PageIndex`
- `topK`：返回候选数量

输出：

- `List<RetrievalCandidate>`

### `PageIndexJson`

负责索引持久化。

```java
PageIndexJson json = new PageIndexJson();
json.save(index, outputStream);
PageIndex restored = json.load(inputStream);
```

适合离线建索引、在线加载索引。

## 4. 索引构建规则

默认会识别这些标题形式：

- Markdown 标题，例如 `## Overview`
- 编号标题，例如 `2.1 Real GDP and Growth Trends`
- 关键字标题，例如 `PART`、`CHAPTER`、`SECTION`、`SCENE`、`ACT`
- 独立的大写标题

构建后的 section 规则：

- 标题到下一个标题之间的正文，会成为当前 section 的 `text`
- `nodeId` 由标题 slug 化生成，重复标题会自动追加序号
- `summary` 优先取 section 的首句或首行，没有正文时回退为标题
- 如果文档没有识别出明显标题，会退化成“按空行分段”的 `Section 1`、`Section 2` 等伪章节

## 5. 返回结果说明

### `PageIndex`

```java
String documentId = index.documentId();
List<TOCNode> toc = index.toc();
List<IndexedSection> sections = index.sections();
```

### `IndexedSection`

字段如下：

- `documentId()`
- `nodeId()`
- `title()`
- `summary()`
- `text()`
- `startOffset()`
- `endOffset()`
- `level()`

说明：

- `text()` 是标题之后的 section 正文
- `startOffset()` / `endOffset()` 是该 section 在原始文档中的区间
- `level()` 是层级深度，一级标题通常为 `1`

### `RetrievalCandidate`

字段如下：

- `rank()`
- `score()`
- `documentId()`
- `nodeId()`
- `title()`
- `summary()`
- `text()`

`score()` 是 PageIndex 通道内部的召回分数，适合和 BM25 / Dense 分数一起进入统一排序逻辑。

## 6. 典型用法

### 6.1 在线构建并查询

```java
String documentText = Files.readString(Path.of("knowledge-base.md"));

PageIndexBuilder builder = new PageIndexBuilder();
PageIndex index = builder.build("report-2026", documentText);

PageIndexRetriever retriever = new PageIndexRetriever();
List<RetrievalCandidate> candidates = retriever.retrieve(
        "commercial real estate risks",
        index,
        3
);

for (RetrievalCandidate candidate : candidates) {
    System.out.println(candidate.rank() + " | " + candidate.score() + " | " + candidate.title());
}
```

### 6.2 离线建索引，在线加载

```java
PageIndexBuilder builder = new PageIndexBuilder();
PageIndexJson json = new PageIndexJson();

PageIndex index = builder.build("report-2026", documentText);
try (OutputStream outputStream = Files.newOutputStream(Path.of("report-2026.pageindex.json"))) {
    json.save(index, outputStream);
}

PageIndex restored;
try (InputStream inputStream = Files.newInputStream(Path.of("report-2026.pageindex.json"))) {
    restored = json.load(inputStream);
}
```

### 6.3 与 BM25 / Dense 合并

下面是一个简化示例，核心思想是把三路候选转成同一种待排序对象：

```java
List<RetrievalCandidate> pageIndexCandidates = retriever.retrieve(query, pageIndex, 5);
List<Bm25Candidate> bm25Candidates = bm25.search(query, 10);
List<DenseCandidate> denseCandidates = dense.search(query, 10);

List<RerankItem> rerankItems = new ArrayList<>();

for (RetrievalCandidate candidate : pageIndexCandidates) {
    rerankItems.add(new RerankItem(
            "pageindex",
            candidate.documentId(),
            candidate.nodeId(),
            candidate.score(),
            candidate.title(),
            candidate.text()
    ));
}

for (Bm25Candidate candidate : bm25Candidates) {
    rerankItems.add(new RerankItem(
            "bm25",
            candidate.documentId(),
            candidate.chunkId(),
            candidate.score(),
            candidate.title(),
            candidate.text()
    ));
}

for (DenseCandidate candidate : denseCandidates) {
    rerankItems.add(new RerankItem(
            "dense",
            candidate.documentId(),
            candidate.chunkId(),
            candidate.score(),
            candidate.title(),
            candidate.text()
    ));
}

List<RerankItem> reranked = reranker.rank(query, rerankItems);
```

推荐做法：

- PageIndex 负责产出结构化章节候选
- BM25 负责关键词精确召回
- Dense 负责语义近邻召回
- 最终统一 rerank，再把高质量候选送入模型

## 7. 注意事项

- 当前版本按 section 粒度返回，不会继续拆成 paragraph 或 sentence
- 返回的 `text()` 保留完整 section 内容，适合后续 rerank 或 prompt 组装
- 如果文档结构越清晰，PageIndex 的召回质量通常越稳定
- 如果你要处理完全无标题的大段文本，建议先在业务侧补一层预分段

## 8. 本地验证命令

```bash
mvn test
mvn package
mvn install
```

测试覆盖了：

- 标题识别和树构建
- 重复标题下的 `nodeId` 去重
- 无标题文档的兜底分段
- 召回排序
- JSON 保存 / 加载后结果一致

## 9. Test 目录里的前后端 Demo

项目里已经提供了一个简单的前后端示例，代码位置如下：

- 后端入口：`src/test/java/ai/vectify/pageindex/demo/PageIndexDemoServer.java`
- 前端页面：`src/test/resources/demo/index.html`
- 前端脚本：`src/test/resources/demo/app.js`
- 前端样式：`src/test/resources/demo/styles.css`

这个 demo 做了两件事：

- 调用 `PageIndexBuilder` 构建索引
- 调用 `PageIndexRetriever` 执行召回并展示结果

### 运行方式

最简单的方式是直接在 IDE 里运行：

- 运行 `PageIndexDemoServer.main()`
- 默认端口是 `8080`
- 浏览器打开 `http://localhost:8080`

如果想用命令行，可以先编译测试代码和测试依赖：

```bash
mvn -DskipTests test-compile dependency:build-classpath "-Dmdep.outputFile=target/test-demo-classpath.txt"
```

然后启动：

PowerShell 示例：

```powershell
$cp = "target/test-classes;target/classes;" + (Get-Content target/test-demo-classpath.txt -Raw)
java -cp $cp ai.vectify.pageindex.demo.PageIndexDemoServer 8080
```

### 页面功能

页面支持：

- 一键加载 `sholay` 和 `fed-report` 两个测试文档
- 输入自定义 `documentId` 和全文内容
- 构建索引后查看 TOC 预览和 section 数量
- 输入 query 和 topK，查看召回到的 section 候选、分数、摘要和正文
