package org.studycircle;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class Models {
    private Models() {}

    public record Student(long id, String name, String email, String passwordHash) {}
    public record Doubt(long id, long ownerId, String owner, String title, String description,
                        boolean resolved, Set<String> tags) {}
    public record Helper(long studentId, String name, Set<String> tags) {}
    public record Match(long studentId, String name, Long doubtId, String detail, List<String> shared, int score) {
        public String key() {
            return doubtId == null ? "helper-" + studentId : "peer-" + studentId + "-" + doubtId;
        }
    }
    public record Matches(Doubt doubt, List<Match> peers, List<Match> helpers) {}

    public enum Outcome {
        RESOLVED("Resolved"), PARTLY("Partly resolved"), OPEN("Still open");

        private final String label;
        Outcome(String label) { this.label = label; }
        public String label() { return label; }
    }
    public record Feedback(Outcome outcome, Integer before, Integer after, String note) {}
    public record Member(long studentId, String name, Long doubtId, Feedback feedback) {}
    public record Meeting(long id, long organizerId, String topic, LocalDateTime time, String location, boolean held) {
        private static final DateTimeFormatter FORMAT =
                DateTimeFormatter.ofPattern("EEE, d MMM yyyy 'at' h:mm a", Locale.ENGLISH);

        public String displayTime() { return time.format(FORMAT); }
    }
}
