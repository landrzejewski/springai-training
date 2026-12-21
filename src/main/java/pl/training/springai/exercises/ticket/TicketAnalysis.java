package pl.training.springai.exercises.ticket;

import java.util.List;

public record TicketAnalysis(
        Sentiment sentiment,
        Category category,
        int urgency,
        List<String> keyIssues,
        String suggestedReply) {
}
