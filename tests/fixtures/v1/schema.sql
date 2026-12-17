CREATE TABLE IF NOT EXISTS schema_version (version INT PRIMARY KEY);
CREATE TABLE IF NOT EXISTS students (
    id VARCHAR(20) PRIMARY KEY, username VARCHAR(80) NOT NULL UNIQUE,
    name VARCHAR(80) NOT NULL, password_hash VARCHAR(250) NOT NULL, revision BIGINT NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS terms (
    id INT PRIMARY KEY, name VARCHAR(100) NOT NULL, weeks INT NOT NULL CHECK(weeks>0),
    credit_limit INT NOT NULL CHECK(credit_limit>0)
);
CREATE TABLE IF NOT EXISTS courses (
    id VARCHAR(20) PRIMARY KEY, term_id INT NOT NULL REFERENCES terms(id), name VARCHAR(100) NOT NULL,
    teacher VARCHAR(80) NOT NULL, credits INT NOT NULL CHECK(credits>0), category VARCHAR(80) NOT NULL,
    day_of_week INT NOT NULL CHECK(day_of_week BETWEEN 1 AND 7),
    start_period INT NOT NULL CHECK(start_period>0), end_period INT NOT NULL CHECK(end_period>=start_period),
    location VARCHAR(100) NOT NULL, description VARCHAR(500) NOT NULL
);
CREATE TABLE IF NOT EXISTS enrollments (
    id VARCHAR(36) PRIMARY KEY, student_id VARCHAR(20) NOT NULL REFERENCES students(id),
    course_id VARCHAR(20) NOT NULL REFERENCES courses(id), UNIQUE(student_id,course_id)
);
CREATE TABLE IF NOT EXISTS remember_tokens (
    token_hash VARCHAR(64) PRIMARY KEY, student_id VARCHAR(20) NOT NULL REFERENCES students(id), expires_at BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS auth_sessions (
    token_hash VARCHAR(64) PRIMARY KEY, student_id VARCHAR(20) NOT NULL REFERENCES students(id),
    csrf_token VARCHAR(64) NOT NULL, expires_at BIGINT NOT NULL, remember_hash VARCHAR(64)
);
