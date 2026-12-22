package pl.training.springai.exercises.kb;

import org.springframework.ai.document.Document;
import org.springframework.ai.document.DocumentTransformer;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Ćwiczenie 4 (dla chętnych): splitter "świadomy struktury" FAQ.
 * <p>
 * {@code TokenTextSplitter} tnie po liczbie tokenów, więc potrafi rozdzielić pytanie i odpowiedź albo skleić
 * końcówkę jednej odpowiedzi z początkiem następnego pytania. Tutaj tniemy po pustych liniach, dzięki czemu każda
 * para pytanie + odpowiedź jest jednym fragmentem, a jej embedding opisuje dokładnie jeden temat.
 * Blok bez słowa "Pytanie:" (np. nagłówek pliku) jest pomijany.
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
