package ai.vectify.pageindex;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PageIndexJsonTest {

    private final PageIndexBuilder builder = new PageIndexBuilder();
    private final PageIndexRetriever retriever = new PageIndexRetriever();
    private final PageIndexJson pageIndexJson = new PageIndexJson();

    @Test
    void savesAndLoadsIndexWithoutChangingRetrievalResults() throws IOException {
        PageIndex original = builder.build("en-guide", TestDocumentLoader.load("english_retrieval_handbook.md"));

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        pageIndexJson.save(original, outputStream);

        PageIndex restored = pageIndexJson.load(new ByteArrayInputStream(outputStream.toByteArray()));
        List<RetrievalCandidate> originalCandidates = retriever.retrieve("feature fusion", original, 1);
        List<RetrievalCandidate> restoredCandidates = retriever.retrieve("feature fusion", restored, 1);

        assertEquals(original.documentId(), restored.documentId());
        assertEquals(original.sections().size(), restored.sections().size());
        assertEquals(original.toc().size(), restored.toc().size());
        assertEquals(originalCandidates.get(0).title(), restoredCandidates.get(0).title());
        assertEquals(originalCandidates.get(0).nodeId(), restoredCandidates.get(0).nodeId());
    }
}
