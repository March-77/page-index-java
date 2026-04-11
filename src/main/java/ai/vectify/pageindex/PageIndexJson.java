package ai.vectify.pageindex;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Objects;

public class PageIndexJson {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    public void save(PageIndex pageIndex, OutputStream outputStream) throws IOException {
        Objects.requireNonNull(pageIndex, "pageIndex");
        Objects.requireNonNull(outputStream, "outputStream");
        MAPPER.writeValue(outputStream, pageIndex);
    }

    public PageIndex load(InputStream inputStream) throws IOException {
        Objects.requireNonNull(inputStream, "inputStream");
        return MAPPER.readValue(inputStream, PageIndex.class);
    }
}
