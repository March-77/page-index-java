package ai.vectify.pageindex;

public record IndexedSection(
        String documentId,
        String nodeId,
        String title,
        String summary,
        String text,
        int startOffset,
        int endOffset,
        int level) {

    public IndexedSection {
        documentId = TextUtils.requireNonBlank(documentId, "documentId");
        nodeId = TextUtils.requireNonBlank(nodeId, "nodeId");
        title = TextUtils.requireNonBlank(title, "title");
        summary = TextUtils.requireNonBlank(summary, "summary");
        text = text == null ? "" : text.trim();
        if (startOffset < 0) {
            throw new IllegalArgumentException("startOffset must be >= 0");
        }
        if (endOffset < startOffset) {
            throw new IllegalArgumentException("endOffset must be >= startOffset");
        }
        if (level < 1) {
            throw new IllegalArgumentException("level must be >= 1");
        }
    }
}
