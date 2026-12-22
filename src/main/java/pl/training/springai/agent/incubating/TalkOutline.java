package pl.training.springai.agent.incubating;

import java.util.List;

public record TalkOutline(String title, String audience, List<String> sections, Integer durationMinutes) {
}
