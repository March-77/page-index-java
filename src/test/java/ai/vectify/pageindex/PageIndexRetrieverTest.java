package ai.vectify.pageindex;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageIndexRetrieverTest {

    private final PageIndexBuilder builder = new PageIndexBuilder();
    private final PageIndexRetriever retriever = new PageIndexRetriever();

    @Test
    void retrievesMarkdownUploadWorkflowFromEnglishGuide() throws IOException {
        PageIndex index = builder.build("en-guide", TestDocumentLoader.load("english_retrieval_handbook.md"));

        List<RetrievalCandidate> candidates = retriever.retrieve("markdown upload workflow", index, 3);

        assertFalse(candidates.isEmpty());
        assertEquals(1, candidates.get(0).rank());
        assertEquals("Markdown Upload Workflow", candidates.get(0).title());
        assertTrue(candidates.get(0).score() > 0.0d);
        assertTrue(candidates.get(0).text().contains("frontend reads the file"));
    }

    @Test
    void retrievesWebhookSectionFromChineseGuide() throws IOException {
        PageIndex index = builder.build("cn-guide", TestDocumentLoader.load("chinese_workflow_guide.md"));

        List<RetrievalCandidate> candidates = retriever.retrieve("Webhook 集成 失败 重试", index, 3);

        assertFalse(candidates.isEmpty());
        assertEquals("Webhook 集成", candidates.get(0).title());
        if (candidates.size() > 1) {
            assertTrue(candidates.get(0).score() >= candidates.get(1).score());
        }
        assertTrue(candidates.stream().allMatch(candidate -> !candidate.text().isBlank()));
    }

    @Test
    void returnsEmptyListWhenNothingMatches() throws IOException {
        PageIndex index = builder.build("en-guide", TestDocumentLoader.load("english_retrieval_handbook.md"));

        List<RetrievalCandidate> candidates = retriever.retrieve("mars colony algae habitat", index, 5);

        assertTrue(candidates.isEmpty());
    }
}
