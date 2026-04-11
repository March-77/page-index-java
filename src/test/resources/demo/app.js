const sampleButtons = document.getElementById("sample-buttons");
const markdownFileInput = document.getElementById("markdown-file");
const documentIdInput = document.getElementById("document-id");
const documentTextInput = document.getElementById("document-text");
const buildButton = document.getElementById("build-index");
const buildStatus = document.getElementById("build-status");
const queryTextInput = document.getElementById("query-text");
const topKInput = document.getElementById("top-k");
const runQueryButton = document.getElementById("run-query");
const queryStatus = document.getElementById("query-status");
const indexSummary = document.getElementById("index-summary");
const tocView = document.getElementById("toc-view");
const results = document.getElementById("results");

let currentIndexId = null;

bootstrap();

async function bootstrap() {
    await loadSamples();
}

async function loadSamples() {
    const response = await fetch("/api/samples");
    const samples = await response.json();

    samples.forEach(sample => {
        const button = document.createElement("button");
        button.type = "button";
        button.className = "chip";
        button.textContent = sample.label;
        button.title = sample.description;
        button.addEventListener("click", async () => {
            buildStatus.textContent = "正在加载示例 Markdown...";
            const sampleResponse = await fetch(`/api/sample?name=${encodeURIComponent(sample.name)}`);
            const payload = await sampleResponse.json();
            documentIdInput.value = payload.documentId;
            documentTextInput.value = payload.documentText;
            queryTextInput.value = payload.defaultQuery;
            markdownFileInput.value = "";
            buildStatus.textContent = `已加载示例：${payload.title}`;
        });
        sampleButtons.appendChild(button);
    });
}

markdownFileInput.addEventListener("change", async event => {
    const file = event.target.files?.[0];
    if (!file) {
        return;
    }

    if (!file.name.toLowerCase().endsWith(".md") && !file.name.toLowerCase().endsWith(".markdown")) {
        buildStatus.textContent = "请上传 .md 或 .markdown 文件";
        markdownFileInput.value = "";
        return;
    }

    const content = await file.text();
    documentTextInput.value = content;
    documentIdInput.value = file.name.replace(/\.(md|markdown)$/i, "");
    buildStatus.textContent = `已载入 Markdown 文件：${file.name}`;
});

buildButton.addEventListener("click", async () => {
    const documentId = documentIdInput.value.trim();
    const documentText = documentTextInput.value.trim();
    if (!documentId || !documentText) {
        buildStatus.textContent = "请先上传 Markdown 文件或加载示例";
        return;
    }

    buildButton.disabled = true;
    runQueryButton.disabled = true;
    buildStatus.textContent = "正在构建索引...";
    results.innerHTML = "";
    queryStatus.textContent = "索引构建中";

    try {
        const response = await fetch("/api/index", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ documentId, documentText })
        });
        const payload = await response.json();
        if (!response.ok) {
            throw new Error(payload.error || "索引构建失败");
        }

        currentIndexId = payload.indexId;
        buildStatus.textContent = "索引构建完成";
        queryStatus.textContent = "可以开始召回了";
        runQueryButton.disabled = false;
        renderIndexSummary(payload);
        renderToc(payload.toc);
    } catch (error) {
        buildStatus.textContent = error.message;
        indexSummary.classList.add("hidden");
        tocView.classList.add("hidden");
    } finally {
        buildButton.disabled = false;
    }
});

runQueryButton.addEventListener("click", async () => {
    const query = queryTextInput.value.trim();
    const topK = Number(topKInput.value || 5);
    if (!currentIndexId) {
        queryStatus.textContent = "请先构建索引";
        return;
    }
    if (!query) {
        queryStatus.textContent = "请输入查询";
        return;
    }

    runQueryButton.disabled = true;
    queryStatus.textContent = "正在召回...";
    results.innerHTML = "";

    try {
        const response = await fetch("/api/retrieve", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ indexId: currentIndexId, query, topK })
        });
        const payload = await response.json();
        if (!response.ok) {
            throw new Error(payload.error || "召回失败");
        }

        queryStatus.textContent = `已返回 ${payload.returnedCount} 条候选`;
        renderResults(payload.candidates);
    } catch (error) {
        queryStatus.textContent = error.message;
    } finally {
        runQueryButton.disabled = false;
    }
});

function renderIndexSummary(payload) {
    indexSummary.classList.remove("hidden");
    indexSummary.innerHTML = `
        <div class="summary-grid">
            <div>
                <span>Index ID</span>
                <strong>${escapeHtml(payload.indexId.slice(0, 8))}</strong>
            </div>
            <div>
                <span>Top-Level TOC</span>
                <strong>${payload.topLevelCount}</strong>
            </div>
            <div>
                <span>Sections</span>
                <strong>${payload.sectionCount}</strong>
            </div>
        </div>
    `;
}

function renderToc(nodes) {
    tocView.classList.remove("hidden");
    tocView.innerHTML = `<h3>TOC 预览</h3><div class="toc-list">${nodes.map(renderTocNode).join("")}</div>`;
}

function renderTocNode(node) {
    const children = (node.nodes || []).map(renderTocNode).join("");
    return `
        <div class="toc-node">
            <strong>${escapeHtml(node.title)}</strong>
            <small>${escapeHtml(node.nodeId)} · ${escapeHtml(node.summary)}</small>
            ${children}
        </div>
    `;
}

function renderResults(candidates) {
    if (!candidates.length) {
        results.innerHTML = `<div class="result-card"><strong>没有命中结果</strong><div class="result-summary">换一个查询试试看，或者确认文档已经成功构建索引。</div></div>`;
        return;
    }

    results.innerHTML = candidates.map(candidate => `
        <article class="result-card">
            <div class="result-top">
                <div>
                    <h3>${escapeHtml(candidate.title)}</h3>
                    <div class="result-meta">#${candidate.rank} · ${escapeHtml(candidate.nodeId)} · ${escapeHtml(candidate.documentId)}</div>
                </div>
                <div class="badge">score ${candidate.score.toFixed(2)}</div>
            </div>
            <div class="result-summary">${escapeHtml(candidate.summary)}</div>
            <div class="result-text">${escapeHtml(candidate.text)}</div>
        </article>
    `).join("");
}

function escapeHtml(value) {
    return String(value)
        .replaceAll("&", "&amp;")
        .replaceAll("<", "&lt;")
        .replaceAll(">", "&gt;")
        .replaceAll("\"", "&quot;")
        .replaceAll("'", "&#39;");
}
