CREATE TABLE IF NOT EXISTS student (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(80) NOT NULL,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;

CREATE TABLE IF NOT EXISTS helper_tag (
    student_id BIGINT NOT NULL,
    tag VARCHAR(32) NOT NULL,
    PRIMARY KEY (student_id, tag),
    FOREIGN KEY (student_id) REFERENCES student(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;

CREATE TABLE IF NOT EXISTS doubt (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    owner_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL,
    description VARCHAR(1500) NOT NULL,
    resolved BOOLEAN NOT NULL DEFAULT FALSE,
    FOREIGN KEY (owner_id) REFERENCES student(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;

CREATE TABLE IF NOT EXISTS doubt_tag (
    doubt_id BIGINT NOT NULL,
    tag VARCHAR(32) NOT NULL,
    PRIMARY KEY (doubt_id, tag),
    FOREIGN KEY (doubt_id) REFERENCES doubt(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;

CREATE TABLE IF NOT EXISTS study_session (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    organizer_id BIGINT NOT NULL,
    topic VARCHAR(100) NOT NULL,
    scheduled_at DATETIME NOT NULL,
    location VARCHAR(160) NOT NULL,
    finished BOOLEAN NOT NULL DEFAULT FALSE,
    FOREIGN KEY (organizer_id) REFERENCES student(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;

CREATE TABLE IF NOT EXISTS session_member (
    session_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    doubt_id BIGINT,
    PRIMARY KEY (session_id, student_id),
    FOREIGN KEY (session_id) REFERENCES study_session(id),
    FOREIGN KEY (student_id) REFERENCES student(id),
    FOREIGN KEY (doubt_id) REFERENCES doubt(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;

CREATE TABLE IF NOT EXISTS feedback (
    session_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    outcome ENUM('RESOLVED', 'PARTLY', 'OPEN') NOT NULL,
    confidence_before TINYINT,
    confidence_after TINYINT,
    note VARCHAR(600) NOT NULL,
    PRIMARY KEY (session_id, student_id),
    FOREIGN KEY (session_id, student_id) REFERENCES session_member(session_id, student_id),
    CHECK ((confidence_before IS NULL AND confidence_after IS NULL) OR
           (confidence_before IS NOT NULL AND confidence_after IS NOT NULL AND
            confidence_before BETWEEN 1 AND 5 AND confidence_after BETWEEN 1 AND 5))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;
