package ai.vectify.pageindex;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageIndexBuilderTest {

    private final PageIndexBuilder builder = new PageIndexBuilder();

    @Test
    void buildsHierarchyFromChineseMarkdownGuide() throws IOException {
        PageIndex index = builder.build("cn-guide", TestDocumentLoader.load("chinese_workflow_guide.md"));

        assertEquals("cn-guide", index.documentId());
        assertEquals(1, index.toc().size());
        assertEquals(11, index.sections().size());
        assertEquals("智能审批平台实战手册", index.toc().get(0).title());
        assertEquals(4, index.toc().get(0).nodes().size());
        assertEquals("平台概览", index.toc().get(0).nodes().get(0).title());
        assertFalse(index.sections().get(2).summary().isBlank());
    }

    @Test
    void buildsHierarchyFromEnglishMarkdownGuide() throws IOException {
        PageIndex index = builder.build("en-guide", TestDocumentLoader.load("english_retrieval_handbook.md"));

        assertEquals(1, index.toc().size());
        assertEquals("Hybrid Retrieval Handbook", index.toc().get(0).title());
        assertEquals(4, index.toc().get(0).nodes().size());
        assertEquals("Recall Channels", index.toc().get(0).nodes().get(1).title());
        assertEquals("PageIndex Channel", index.toc().get(0).nodes().get(1).nodes().get(0).title());
        assertEquals(12, index.sections().size());
    }

    @Test
    void deduplicatesNodeIdsForRepeatedHeadings() {
        String document = """
                SECTION 1
                Alpha paragraph.

                SECTION 1
                Beta paragraph.
                """;

        PageIndex index = builder.build("duplicates", document);

        assertEquals(2, index.sections().size());
        assertEquals("section-1", index.sections().get(0).nodeId());
        assertEquals("section-1-2", index.sections().get(1).nodeId());
    }

    @Test
    void fallsBackToParagraphSectionsWhenNoHeadingsExist() {
        String document = """
                First paragraph about a retrieval pipeline without explicit headings.

                Second paragraph covering how reranking consumes candidates from multiple recall channels.
                """;

        PageIndex index = builder.build("plain-text", document);

        assertEquals(2, index.sections().size());
        assertEquals("Section 1", index.sections().get(0).title());
        assertEquals("Section 2", index.sections().get(1).title());
        assertEquals(2, index.toc().size());
    }
}
