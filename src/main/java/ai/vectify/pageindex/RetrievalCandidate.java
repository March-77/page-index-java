package ai.vectify.pageindex;

public record RetrievalCandidate(
        int rank,
        double score,
        String documentId,
        String nodeId,
        String title,
        String summary,
        String text) {

    public RetrievalCandidate {
        if (rank < 1) {
            throw new IllegalArgumentException("rank must be >= 1");
        }
        if (Double.isNaN(score) || Double.isInfinite(score)) {
            throw new IllegalArgumentException("score must be a finite number");
        }
        documentId = TextUtils.requireNonBlank(documentId, "documentId");
        nodeId = TextUtils.requireNonBlank(nodeId, "nodeId");
        title = TextUtils.requireNonBlank(title, "title");
        summary = TextUtils.requireNonBlank(summary, "summary");
        text = text == null ? "" : text;
    }
}
