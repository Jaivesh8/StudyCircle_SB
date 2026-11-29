package org.studycircle;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.studycircle.Models.*;

final class Matching {
    private static final Comparator<Match> ORDER = Comparator.comparingInt(Match::score).reversed()
            .thenComparing(Match::name, String.CASE_INSENSITIVE_ORDER)
            .thenComparingLong(Match::studentId)
            .thenComparing(Match::doubtId, Comparator.nullsLast(Comparator.naturalOrder()));

    private Matching() {}

    static Set<String> tags(String input) {
        Set<String> tags = new LinkedHashSet<>();
        for (String value : input.split(",")) {
            String tag = value.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (tag.isEmpty()) continue;
            if (tag.length() > 32) throw new IllegalArgumentException("Use at most 32 characters per tag.");
            tags.add(tag);
        }
        if (tags.size() > 8) throw new IllegalArgumentException("Use at most eight different tags.");
        return tags;
    }

    static Matches find(Doubt query, List<Doubt> openDoubts, List<Helper> helpers) {
        Map<Long, Match> best = new HashMap<>();
        for (Doubt candidate : openDoubts) {
            if (query.ownerId() == candidate.ownerId()) continue;
            Match match = score(query, candidate.ownerId(), candidate.owner(), candidate.id(),
                    candidate.title(), candidate.tags());
            if (match.score() > 0) best.merge(match.studentId(), match,
                    (first, second) -> ORDER.compare(first, second) <= 0 ? first : second);
        }
        List<Match> volunteers = helpers.stream().filter(helper -> helper.studentId() != query.ownerId())
                .map(helper -> score(query, helper.studentId(), helper.name(), null, "Volunteered to help", helper.tags()))
                .filter(match -> match.score() > 0).sorted(ORDER).toList();
        return new Matches(query, best.values().stream().sorted(ORDER).toList(), volunteers);
    }

    private static Match score(Doubt query, long id, String name, Long doubtId, String detail, Set<String> tags) {
        List<String> shared = query.tags().stream().filter(tags::contains).sorted().toList();
        return new Match(id, name, doubtId, detail, shared, Math.round(100f * shared.size() / query.tags().size()));
    }
}
