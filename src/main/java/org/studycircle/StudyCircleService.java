package org.studycircle;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.studycircle.Models.*;

@Service
class StudyCircleService {
    private final StudyCircleRepository repository;
    private final PasswordEncoder passwords;

    StudyCircleService(StudyCircleRepository repository, PasswordEncoder passwords) {
        this.repository = repository;
        this.passwords = passwords;
    }

    void register(String name, String email, String password) {
        String normalized = required(email, "Email", 254).toLowerCase(Locale.ROOT);
        if (!normalized.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
        if (password.isBlank() || password.length() < 8 || password.length() > 128) {
            throw new IllegalArgumentException("Use a password with 8 to 128 characters.");
        }
        try {
            repository.addStudent(required(name, "Name", 80), normalized, passwords.encode(password));
        } catch (DuplicateKeyException error) {
            throw new IllegalArgumentException("An account already uses that email.");
        }
    }

    @Transactional
    public long postDoubt(long studentId, String title, String description, String tags) {
        Set<String> parsed = Matching.tags(tags);
        if (parsed.isEmpty()) throw new IllegalArgumentException("Add at least one topic tag.");
        return repository.addDoubt(studentId, required(title, "Title", 100),
                required(description, "Description", 1500), parsed);
    }

    @Transactional
    public void updateTopics(long studentId, String tags) {
        repository.replaceHelperTags(studentId, Matching.tags(tags));
    }

    Matches matches(long studentId, long doubtId) {
        Doubt doubt = repository.ownDoubt(studentId, doubtId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (doubt.resolved()) throw new ResponseStatusException(HttpStatus.CONFLICT, "This doubt is already resolved.");
        return Matching.find(doubt, repository.openDoubts(), repository.helpers());
    }

    @Transactional
    public long book(long studentId, long doubtId, List<String> choices, String time, String location) {
        if (choices == null || choices.isEmpty() || choices.size() > 3) {
            throw new IllegalArgumentException("Choose one to three classmates for the session.");
        }
        LocalDateTime scheduled;
        try {
            scheduled = LocalDateTime.parse(time);
        } catch (DateTimeParseException error) {
            throw new IllegalArgumentException("Enter a valid meeting date and time.");
        }
        if (!scheduled.isAfter(LocalDateTime.now()) || scheduled.getYear() > 9999) {
            throw new IllegalArgumentException("Choose a future date and time.");
        }
        String place = required(location, "Meeting place", 160);

        Matches current = matches(studentId, doubtId);
        Map<String, Match> eligible = new HashMap<>();
        current.peers().forEach(match -> eligible.put(match.key(), match));
        current.helpers().forEach(match -> eligible.put(match.key(), match));
        Set<Long> students = new HashSet<>();
        Set<Long> linkedDoubts = new TreeSet<>(Set.of(doubtId));
        List<Match> chosen = choices.stream().map(key -> {
            Match match = eligible.get(key);
            if (match == null) throw new IllegalArgumentException("A match changed. Check the list and try again.");
            if (!students.add(match.studentId())) throw new IllegalArgumentException("Choose each classmate only once.");
            if (match.doubtId() != null) linkedDoubts.add(match.doubtId());
            return match;
        }).toList();
        for (long linked : linkedDoubts) {
            if (!repository.lockOpenDoubt(linked)) {
                throw new IllegalArgumentException("A linked doubt has been resolved.");
            }
        }
        long meeting = repository.addMeeting(current.doubt(), scheduled, place);
        repository.addMember(meeting, studentId, doubtId);
        chosen.forEach(match -> repository.addMember(meeting, match.studentId(), match.doubtId()));
        return meeting;
    }

    Meeting meeting(long studentId, long meetingId) {
        return repository.meetingFor(studentId, meetingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    void markHeld(long studentId, long meetingId) {
        Meeting meeting = meeting(studentId, meetingId);
        if (meeting.organizerId() != studentId) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (!repository.markHeld(meetingId, studentId)) {
            throw new IllegalArgumentException("The session is already marked as held.");
        }
    }

    @Transactional
    public void feedback(long studentId, long meetingId, String outcome, Integer before, Integer after, String note) {
        Meeting meeting = meeting(studentId, meetingId);
        if (!meeting.held()) throw new IllegalArgumentException("Feedback opens after the organizer marks the session as held.");
        Member current = repository.members(meetingId).stream().filter(member -> member.studentId() == studentId)
                .findFirst().orElseThrow();
        Outcome result;
        try {
            result = Outcome.valueOf(outcome);
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("Choose a feedback outcome.");
        }
        if ((before == null) != (after == null)) {
            throw new IllegalArgumentException("Enter both confidence ratings or leave both blank.");
        }
        if (before != null && (current.doubtId() == null || before < 1 || before > 5 || after < 1 || after > 5)) {
            throw new IllegalArgumentException("Learners can enter confidence ratings from 1 to 5.");
        }
        if (note.length() > 600) throw new IllegalArgumentException("Use at most 600 characters in your note.");
        try {
            repository.addFeedback(meetingId, studentId, new Feedback(result, before, after, note.strip()));
        } catch (DuplicateKeyException error) {
            throw new IllegalArgumentException("You already sent feedback for this session.");
        }
        if (result == Outcome.RESOLVED && current.doubtId() != null) {
            repository.resolveDoubt(current.doubtId(), studentId);
        }
    }

    private static String required(String input, String field, int limit) {
        String value = input.strip();
        if (value.isEmpty() || value.length() > limit) {
            throw new IllegalArgumentException(field + " must contain 1 to " + limit + " characters.");
        }
        return value;
    }
}
