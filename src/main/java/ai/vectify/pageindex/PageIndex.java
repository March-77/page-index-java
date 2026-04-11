package ai.vectify.pageindex;

import java.util.List;

public record PageIndex(String documentId, List<TOCNode> toc, List<IndexedSection> sections) {

    public PageIndex {
        documentId = TextUtils.requireNonBlank(documentId, "documentId");
        toc = toc == null ? List.of() : List.copyOf(toc);
        sections = sections == null ? List.of() : List.copyOf(sections);
    }
}
