package org.studycircle;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import static org.studycircle.Models.*;

@Repository
class StudyCircleRepository {
    private final JdbcTemplate sql;

    StudyCircleRepository(JdbcTemplate sql) {
        this.sql = sql;
    }

    Optional<Student> findStudent(String email) {
        return sql.query("SELECT id, name, email, password_hash FROM student WHERE email = ?",
                (row, index) -> new Student(row.getLong("id"), row.getString("name"),
                        row.getString("email"), row.getString("password_hash")), email).stream().findFirst();
    }

    void addStudent(String name, String email, String hash) {
        sql.update("INSERT INTO student (name, email, password_hash) VALUES (?, ?, ?)", name, email, hash);
    }

    List<String> helperTags(long studentId) {
        return sql.queryForList("SELECT tag FROM helper_tag WHERE student_id = ? ORDER BY tag",
                String.class, studentId);
    }

    List<Helper> helpers() {
        return sql.query("""
                SELECT s.id, s.name, h.tag FROM helper_tag h JOIN student s ON s.id = h.student_id
                ORDER BY s.id, h.tag
                """, rows -> {
            Map<Long, Helper> grouped = new LinkedHashMap<>();
            while (rows.next()) {
                long id = rows.getLong("id");
                if (!grouped.containsKey(id)) {
                    grouped.put(id, new Helper(id, rows.getString("name"), new LinkedHashSet<>()));
                }
                grouped.get(id).tags().add(rows.getString("tag"));
            }
            return List.copyOf(grouped.values());
        });
    }

    void replaceHelperTags(long studentId, Set<String> tags) {
        sql.queryForObject("SELECT id FROM student WHERE id = ? FOR UPDATE", Long.class, studentId);
        sql.update("DELETE FROM helper_tag WHERE student_id = ?", studentId);
        saveTags("INSERT INTO helper_tag (student_id, tag) VALUES (?, ?)", studentId, tags);
    }

    long addDoubt(long ownerId, String title, String description, Set<String> tags) {
        long id = insert("INSERT INTO doubt (owner_id, title, description) VALUES (?, ?, ?)",
                ownerId, title, description);
        saveTags("INSERT INTO doubt_tag (doubt_id, tag) VALUES (?, ?)", id, tags);
        return id;
    }

    private void saveTags(String statement, long id, Set<String> tags) {
        sql.batchUpdate(statement, tags.stream().map(tag -> new Object[]{id, tag}).toList());
    }

    List<Doubt> openDoubts() {
        return doubts("WHERE d.resolved = FALSE");
    }

    List<Doubt> ownDoubts(long studentId) {
        return doubts("WHERE d.owner_id = ?", studentId);
    }

    Optional<Doubt> ownDoubt(long studentId, long id) {
        return doubts("WHERE d.owner_id = ? AND d.id = ?", studentId, id).stream().findFirst();
    }

    private List<Doubt> doubts(String where, Object... args) {
        return sql.query("""
                SELECT d.id, d.owner_id, s.name, d.title, d.description, d.resolved, t.tag
                FROM doubt d JOIN student s ON s.id = d.owner_id JOIN doubt_tag t ON t.doubt_id = d.id
                """ + where + " ORDER BY d.id DESC, t.tag", rows -> {
            Map<Long, Doubt> grouped = new LinkedHashMap<>();
            while (rows.next()) {
                long id = rows.getLong("id");
                if (!grouped.containsKey(id)) {
                    grouped.put(id, new Doubt(id, rows.getLong("owner_id"), rows.getString("name"),
                            rows.getString("title"), rows.getString("description"),
                            rows.getBoolean("resolved"), new LinkedHashSet<>()));
                }
                grouped.get(id).tags().add(rows.getString("tag"));
            }
            return List.copyOf(grouped.values());
        }, args);
    }

    boolean lockOpenDoubt(long id) {
        return !sql.queryForList("SELECT id FROM doubt WHERE id = ? AND resolved = FALSE FOR UPDATE",
                Long.class, id).isEmpty();
    }

    long addMeeting(Doubt organizerDoubt, LocalDateTime time, String location) {
        return insert("INSERT INTO study_session (organizer_id, topic, scheduled_at, location) VALUES (?, ?, ?, ?)",
                organizerDoubt.ownerId(), organizerDoubt.title(), time, location);
    }

    void addMember(long meetingId, long studentId, Long doubtId) {
        sql.update("INSERT INTO session_member (session_id, student_id, doubt_id) VALUES (?, ?, ?)",
                meetingId, studentId, doubtId);
    }

    List<Meeting> meetings(long studentId) {
        return sql.query("""
                SELECT m.* FROM study_session m JOIN session_member p ON p.session_id = m.id
                WHERE p.student_id = ? ORDER BY m.finished, m.scheduled_at DESC, m.id DESC
                """, (row, index) -> meeting(row), studentId);
    }

    Optional<Meeting> meetingFor(long studentId, long meetingId) {
        return sql.query("""
                SELECT m.* FROM study_session m JOIN session_member p ON p.session_id = m.id
                WHERE p.student_id = ? AND m.id = ?
                """, (row, index) -> meeting(row), studentId, meetingId).stream().findFirst();
    }

    private static Meeting meeting(ResultSet row) throws SQLException {
        return new Meeting(row.getLong("id"), row.getLong("organizer_id"), row.getString("topic"),
                row.getObject("scheduled_at", LocalDateTime.class), row.getString("location"),
                row.getBoolean("finished"));
    }

    List<Member> members(long meetingId) {
        return sql.query("""
                SELECT m.student_id, s.name, m.doubt_id, f.outcome, f.confidence_before, f.confidence_after, f.note
                FROM session_member m JOIN student s ON s.id = m.student_id
                LEFT JOIN feedback f ON f.session_id = m.session_id AND f.student_id = m.student_id
                WHERE m.session_id = ? ORDER BY s.name, s.id
                """, (row, index) -> {
            String outcome = row.getString("outcome");
            Feedback feedback = outcome == null ? null : new Feedback(Outcome.valueOf(outcome),
                    row.getObject("confidence_before", Integer.class),
                    row.getObject("confidence_after", Integer.class), row.getString("note"));
            return new Member(row.getLong("student_id"), row.getString("name"),
                    row.getObject("doubt_id", Long.class), feedback);
        }, meetingId);
    }

    boolean markHeld(long meetingId, long organizerId) {
        return sql.update("UPDATE study_session SET finished = TRUE WHERE id = ? AND organizer_id = ? AND NOT finished",
                meetingId, organizerId) == 1;
    }

    void addFeedback(long meetingId, long studentId, Feedback feedback) {
        sql.update("""
                INSERT INTO feedback (session_id, student_id, outcome, confidence_before, confidence_after, note)
                VALUES (?, ?, ?, ?, ?, ?)
                """, meetingId, studentId, feedback.outcome().name(), feedback.before(), feedback.after(), feedback.note());
    }

    void resolveDoubt(long doubtId, long studentId) {
        sql.update("UPDATE doubt SET resolved = TRUE WHERE id = ? AND owner_id = ?", doubtId, studentId);
    }

    private long insert(String statement, Object... values) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        sql.update(connection -> {
            PreparedStatement prepared = connection.prepareStatement(statement, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < values.length; i++) prepared.setObject(i + 1, values[i]);
            return prepared;
        }, key);
        Number id = key.getKey();
        if (id == null) throw new IllegalStateException("MySQL did not return a record ID.");
        return id.longValue();
    }
}
