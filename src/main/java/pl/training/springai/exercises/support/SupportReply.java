package pl.training.springai.exercises.support;

import org.springframework.ai.document.Document;

import java.util.List;

public record SupportReply(String answer, List<Document> documents) {
}
