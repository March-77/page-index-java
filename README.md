# PageIndex Java

`pageindexjava` 是一个纯 Java 的结构化召回库。

它的目标不是生成答案，而是把一份有层级结构的文档解析成可解释的 section 索引，再根据查询返回一组带分数的候选 section。这个召回结果可以和 BM25、Dense Retrieval 一起进入统一排序，最后再交给模型。

## 项目原理

### 1. 结构优先，而不是切块优先

很多检索系统会先把文档粗暴切成固定长度 chunk，再去做 BM25 或向量检索。这样做实现简单，但也会带来两个问题：

- 一个 chunk 经常会截断自然段和章节边界
- 检索命中的往往是“字面相似片段”，不一定是“文档里真正负责解释这个问题的章节”

PageIndex 的思路是先识别文档结构，再做召回。

它把文档看成一棵目录树：

```text
Document
  -> Heading / Subheading / Section
  -> IndexedSection list
  -> Ranked retrieval candidates
```

也就是说，PageIndex 不是先问“哪一段文本最像查询”，而是先问“这份文档的章节边界在哪里，哪些章节应该作为独立召回单元存在”。

### 2. 先建索引，再查索引

项目的核心流程分成两步。

第一步是建索引：

- 读取原始文档
- 识别 Markdown 标题、编号标题、`PART`、`CHAPTER`、`SECTION`、`SCENE`、`ACT` 等层级信号
- 为每个标题生成一个 section
- 提取标题下方到下一个标题之间的正文
- 生成 `nodeId`、`summary`、`level`、offset 等元数据

第二步是召回：

- 对 query 做标准化
- 对标题、摘要、正文分别做匹配
- 按权重组合分数
- 返回 `topK` 个 section 级候选

因此，PageIndex 本质上是一个“结构化召回通道”，不是一个问答系统。

### 3. 为什么它适合和 BM25 / Dense 一起用

三种通道各自擅长的点不一样：

- PageIndex：擅长有章节结构的文档，适合找“应该去哪一节看”
- BM25：擅长精确关键词、标识符、术语命中
- Dense：擅长语义近似、改写表达、同义说法

实际系统里，最稳妥的做法通常不是三选一，而是三路一起召回：

1. PageIndex 返回结构化章节候选
2. BM25 返回词面高相关候选
3. Dense 返回语义近邻候选
4. 将三路结果合并后统一 rerank
5. 再把排序后的少量高质量候选交给模型

这也是这个项目当前的定位。

## 核心设计

### `PageIndexBuilder`

负责把原始文档转换成 `PageIndex`。

它输出两类数据：

- `toc()`：保留目录树结构
- `sections()`：保留扁平 section 列表，方便召回

### `PageIndexRetriever`

负责根据 query 返回 `List<RetrievalCandidate>`。

排序时会综合考虑：

- 标题命中
- 摘要命中
- 正文命中
- query 全覆盖程度
- 连续短语命中
- token 顺序命中
- section 长度和层级

这里的目标不是做一个复杂学习排序器，而是提供一个简单、稳定、可解释的结构化召回分数。

### `PageIndexJson`

负责序列化和反序列化索引。

这样你可以：

- 离线建索引
- 在线直接加载 JSON
- 避免每次查询都重新解析原始 Markdown 文件

## 为什么默认推荐 Markdown

虽然库本身接收的是 `String documentText`，但它最适合的输入是结构清晰的 Markdown 文档。

原因很直接：

- Markdown 标题天然提供了层级信息
- section 边界稳定，适合生成可解释的召回单元
- 文档上传和解析都比较简单
- 适合作为知识库、手册、规范、报告的统一格式

这也是为什么测试资源和 demo 现在都改成了 `.md` 文件。

## 当前示例

项目里带了两个 Markdown 示例文档：

- [chinese_workflow_guide.md](./src/test/resources/chinese_workflow_guide.md)
- [english_retrieval_handbook.md](./src/test/resources/english_retrieval_handbook.md)

它们分别用于演示：

- 中文流程制度型文档的结构化召回
- 英文检索架构型文档的结构化召回

## Demo 应用

`src/test` 目录下提供了一个简单的前后端 demo。

- 后端入口：
  [PageIndexDemoServer.java](C:/Users/zhangzherui/Desktop/Project/page-index-java/src/test/java/ai/vectify/pageindex/demo/PageIndexDemoServer.java)
- 前端页面：
  [index.html](C:/Users/zhangzherui/Desktop/Project/page-index-java/src/test/resources/demo/index.html)

这个 demo 的重点不是问答，而是演示完整的 Markdown 召回链路：

1. 上传 `.md` 文件
2. 前端读取 Markdown 内容
3. 后端构建 `PageIndex`
4. 输入 query
5. 查看召回到的 section、分数、摘要和正文

你也可以直接加载内置的中英文 Markdown 示例，不需要自己准备文件。

## 如何运行

### 构建和测试

```bash
mvn test
mvn package
```

### 启动 demo

最简单的方式是直接在 IDE 中运行 `PageIndexDemoServer.main()`。

启动后访问：

```text
http://localhost:8080
```

页面支持：

- 上传 `.md` 文件
- 加载内置 Markdown 示例
- 构建索引
- 输入查询并查看召回结果

## Maven 坐标

```xml
<dependency>
    <groupId>ai.vectify</groupId>
    <artifactId>pageindexjava</artifactId>
    <version>1.0-SNAPSHOT</version>
</dependency>
```

本地安装：

```bash
mvn install
```

## 对外 API

```java
PageIndexBuilder builder = new PageIndexBuilder();
PageIndex index = builder.build("doc-1", markdownText);

PageIndexRetriever retriever = new PageIndexRetriever();
List<RetrievalCandidate> candidates = retriever.retrieve("markdown upload workflow", index, 5);

PageIndexJson json = new PageIndexJson();
json.save(index, outputStream);
PageIndex restored = json.load(inputStream);
```

## 测试覆盖

当前测试覆盖了这些场景：

- Markdown 层级标题解析
- 中英文示例文档建索引
- section 层级和 `nodeId` 生成
- 结构化召回排序
- JSON 保存与加载后结果一致

## 项目定位

最后强调一次，这个项目现在的职责是：

- 解析文档结构
- 生成结构化索引
- 返回召回候选

它不负责：

- 调用 LLM
- 生成最终答案
- 代替 BM25 或 Dense

更准确地说，它是一个可以并入混合检索系统的结构化召回通道。
