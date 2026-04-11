package ai.vectify.pageindex.demo;

import ai.vectify.pageindex.PageIndex;
import ai.vectify.pageindex.PageIndexBuilder;
import ai.vectify.pageindex.PageIndexRetriever;
import ai.vectify.pageindex.RetrievalCandidate;
import ai.vectify.pageindex.TOCNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

public class PageIndexDemoServer {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);
    private static final PageIndexBuilder BUILDER = new PageIndexBuilder();
    private static final PageIndexRetriever RETRIEVER = new PageIndexRetriever();
    private static final Map<String, PageIndex> INDEX_STORE = new ConcurrentHashMap<>();
    private static final Map<String, SampleDocument> SAMPLE_DOCUMENTS = Map.of(
            "cn-guide",
            new SampleDocument(
                    "cn-guide",
                    "中文审批平台示例",
                    "Chinese Markdown guide with workflow, audit, and webhook sections.",
                    "Webhook 集成 失败 重试",
                    "chinese_workflow_guide.md"),
            "en-guide",
            new SampleDocument(
                    "en-guide",
                    "English retrieval handbook",
                    "English Markdown handbook covering PageIndex, BM25, dense retrieval, and reranking.",
                    "markdown upload workflow",
                    "english_retrieval_handbook.md"));

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api/samples", exchange -> handle(exchange, "GET", PageIndexDemoServer::handleSamples));
        server.createContext("/api/sample", exchange -> handle(exchange, "GET", PageIndexDemoServer::handleSample));
        server.createContext("/api/index", exchange -> handle(exchange, "POST", PageIndexDemoServer::handleBuildIndex));
        server.createContext("/api/retrieve", exchange -> handle(exchange, "POST", PageIndexDemoServer::handleRetrieve));
        server.createContext("/", PageIndexDemoServer::handleStatic);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();

        System.out.println("PageIndex demo server is running at http://localhost:" + port);
        System.out.println("Open the URL in a browser, then build an index and try retrieval queries.");
    }

    private static void handleSamples(HttpExchange exchange) throws IOException {
        List<SampleInfo> samples = SAMPLE_DOCUMENTS.values().stream()
                .map(sample -> new SampleInfo(sample.id(), sample.label(), sample.description()))
                .toList();
        writeJson(exchange, 200, samples);
    }

    private static void handleSample(HttpExchange exchange) throws IOException {
        String name = queryParameter(exchange.getRequestURI(), "name");
        SampleDocument sample = SAMPLE_DOCUMENTS.get(name);
        if (sample == null) {
            writeJson(exchange, 404, Map.of("error", "Unknown sample: " + name));
            return;
        }

        String documentText = loadUtf8Resource(sample.resourcePath());
        writeJson(exchange, 200, new SamplePayload(sample.id(), sample.label(), sample.defaultQuery(), documentText));
    }

    private static void handleBuildIndex(HttpExchange exchange) throws IOException {
        BuildIndexRequest request = readJson(exchange, BuildIndexRequest.class);
        if (request == null || isBlank(request.documentId()) || isBlank(request.documentText())) {
            writeJson(exchange, 400, Map.of("error", "documentId and documentText are required"));
            return;
        }

        PageIndex index = BUILDER.build(request.documentId().trim(), request.documentText());
        String indexId = UUID.randomUUID().toString();
        INDEX_STORE.put(indexId, index);

        writeJson(exchange, 200, new BuildIndexResponse(
                indexId,
                index.documentId(),
                index.toc().size(),
                index.sections().size(),
                index.toc(),
                index.sections().stream()
                        .limit(8)
                        .map(section -> new SectionPreview(
                                section.nodeId(),
                                section.title(),
                                section.summary(),
                                section.level()))
                        .toList()));
    }

    private static void handleRetrieve(HttpExchange exchange) throws IOException {
        RetrieveRequest request = readJson(exchange, RetrieveRequest.class);
        if (request == null || isBlank(request.indexId()) || isBlank(request.query())) {
            writeJson(exchange, 400, Map.of("error", "indexId and query are required"));
            return;
        }

        PageIndex index = INDEX_STORE.get(request.indexId());
        if (index == null) {
            writeJson(exchange, 404, Map.of("error", "Index not found. Build an index first."));
            return;
        }

        int topK = request.topK() == null ? 5 : Math.max(1, Math.min(request.topK(), 20));
        List<RetrievalCandidate> candidates = RETRIEVER.retrieve(request.query(), index, topK);
        writeJson(exchange, 200, new RetrieveResponse(
                request.indexId(),
                request.query(),
                candidates.size(),
                candidates));
    }

    private static void handleStatic(HttpExchange exchange) throws IOException {
        if (!List.of("GET", "HEAD").contains(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().add("Allow", "GET, HEAD");
            exchange.sendResponseHeaders(405, -1);
            exchange.close();
            return;
        }

        String requestPath = exchange.getRequestURI().getPath();
        String resourcePath = resolveStaticResourcePath(requestPath);
        byte[] content = loadStaticResource(resourcePath);
        if (content == null) {
            byte[] notFound = "Not Found".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
            exchange.sendResponseHeaders(404, notFound.length);
            try (OutputStream outputStream = exchange.getResponseBody()) {
                outputStream.write(notFound);
            }
            return;
        }

        exchange.getResponseHeaders().set("Content-Type", contentType(resourcePath));
        if ("HEAD".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
            return;
        }

        exchange.sendResponseHeaders(200, content.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(content);
        }
    }

    private static void handle(HttpExchange exchange, String expectedMethod, ExchangeHandler handler) throws IOException {
        if (!Objects.equals(exchange.getRequestMethod(), expectedMethod)) {
            exchange.getResponseHeaders().add("Allow", expectedMethod);
            exchange.sendResponseHeaders(405, -1);
            exchange.close();
            return;
        }
        handler.handle(exchange);
    }

    private static <T> T readJson(HttpExchange exchange, Class<T> type) throws IOException {
        try (InputStream inputStream = exchange.getRequestBody()) {
            return MAPPER.readValue(inputStream, type);
        }
    }

    private static void writeJson(HttpExchange exchange, int statusCode, Object body) throws IOException {
        byte[] payload = MAPPER.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, payload.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(payload);
        }
    }

    private static String queryParameter(URI uri, String key) {
        String rawQuery = uri.getRawQuery();
        if (rawQuery == null || rawQuery.isBlank()) {
            return null;
        }

        Map<String, String> parameters = new LinkedHashMap<>();
        for (String pair : rawQuery.split("&")) {
            String[] parts = pair.split("=", 2);
            String parameterKey = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String parameterValue = parts.length > 1
                    ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8)
                    : "";
            parameters.put(parameterKey, parameterValue);
        }
        return parameters.get(key);
    }

    private static String resolveStaticResourcePath(String requestPath) {
        if (requestPath == null || "/".equals(requestPath)) {
            return "demo/index.html";
        }

        String sanitized = requestPath.startsWith("/") ? requestPath.substring(1) : requestPath;
        if (sanitized.isBlank() || sanitized.contains("..")) {
            return "demo/index.html";
        }
        return "demo/" + sanitized;
    }

    private static byte[] loadStaticResource(String resourcePath) throws IOException {
        try (InputStream inputStream = PageIndexDemoServer.class.getClassLoader().getResourceAsStream(resourcePath)) {
            return inputStream == null ? null : inputStream.readAllBytes();
        }
    }

    private static String loadUtf8Resource(String resourcePath) throws IOException {
        try (InputStream inputStream = PageIndexDemoServer.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (inputStream == null) {
                throw new IOException("Resource not found: " + resourcePath);
            }
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String contentType(String resourcePath) {
        if (resourcePath.endsWith(".html")) {
            return "text/html; charset=UTF-8";
        }
        if (resourcePath.endsWith(".css")) {
            return "text/css; charset=UTF-8";
        }
        if (resourcePath.endsWith(".js")) {
            return "application/javascript; charset=UTF-8";
        }
        return "application/octet-stream";
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    @FunctionalInterface
    private interface ExchangeHandler {
        void handle(HttpExchange exchange) throws IOException;
    }

    private record SampleDocument(String id, String label, String description, String defaultQuery, String resourcePath) {
    }

    private record SampleInfo(String name, String label, String description) {
    }

    private record SamplePayload(String documentId, String title, String defaultQuery, String documentText) {
    }

    private record BuildIndexRequest(String documentId, String documentText) {
    }

    private record SectionPreview(String nodeId, String title, String summary, int level) {
    }

    private record BuildIndexResponse(
            String indexId,
            String documentId,
            int topLevelCount,
            int sectionCount,
            List<TOCNode> toc,
            List<SectionPreview> sectionPreviews) {
    }

    private record RetrieveRequest(String indexId, String query, Integer topK) {
    }

    private record RetrieveResponse(
            String indexId,
            String query,
            int returnedCount,
            List<RetrievalCandidate> candidates) {
    }
}
