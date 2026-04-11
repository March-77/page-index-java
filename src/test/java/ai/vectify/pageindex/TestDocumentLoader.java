package ai.vectify.pageindex;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

final class TestDocumentLoader {

    private TestDocumentLoader() {
    }

    static String load(String resourceName) throws IOException {
        try (InputStream inputStream = TestDocumentLoader.class.getClassLoader().getResourceAsStream(resourceName)) {
            if (inputStream == null) {
                throw new IOException("Resource not found: " + resourceName);
            }
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
