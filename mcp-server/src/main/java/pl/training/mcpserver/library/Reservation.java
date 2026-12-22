package pl.training.mcpserver.library;

import java.time.Instant;

public record Reservation(String reservationNumber, String title, String readerName, Instant reservedAt) {
}
