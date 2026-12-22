package pl.training.springai.exercises.safety;

import java.time.Instant;

public record SafetyEvent(Instant timestamp, String sessionId, String guard, String action, String reason, String inputExcerpt) {
}
