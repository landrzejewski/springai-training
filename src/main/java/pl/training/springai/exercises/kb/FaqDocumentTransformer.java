package pl.training.springai.exercises.kb;

import org.springframework.ai.document.Document;
import org.springframework.ai.document.DocumentTransformer;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Splits an FAQ by its structure, one chunk per question with its answer. A token-based splitter could separate them.
 */
public class FaqDocumentTransformer implements DocumentTransformer {

    private static final Pattern BLANK_LINES = Pattern.compile("\\R\\s*\\R");

    @Override
    public List<Document> apply(List<Document> documents) {
        return documents.stream()
                .flatMap(document -> {
                    var blocks = BLANK_LINES.split(document.getText());
                    var index = new int[]{0};
                    return Arrays.stream(blocks)
                            .map(String::strip)
                            .filter(block -> block.startsWith("Pytanie:"))
                            .map(block -> {
                                var metadata = new HashMap<>(document.getMetadata());
                                metadata.put("parent_document_id", document.getId());
                                metadata.put("chunk_index", index[0]++);
                                return new Document(block, metadata);
                            });
                })
                .toList();
    }

}
