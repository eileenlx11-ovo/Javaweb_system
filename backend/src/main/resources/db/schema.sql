CREATE TABLE IF NOT EXISTS schema_version (
    version INT PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS users (
    id VARCHAR(20) PRIMARY KEY,
    username VARCHAR(80) NOT NULL UNIQUE,
    name VARCHAR(80) NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('ADMIN', 'TEACHER', 'STUDENT')),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    department VARCHAR(80) NOT NULL DEFAULT '',
    grade INT NOT NULL DEFAULT 2024,
    major VARCHAR(80) NOT NULL DEFAULT '',
    password_hash VARCHAR(250) NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    created_at BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS terms (
    id INT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    weeks INT NOT NULL CHECK (weeks > 0),
    credit_limit INT NOT NULL CHECK (credit_limit > 0),
    selection_start BIGINT NOT NULL,
    selection_end BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS selection_batches (
    id VARCHAR(36) PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    target_grade INT NOT NULL DEFAULT 0,
    target_major VARCHAR(80) NOT NULL DEFAULT '',
    start_time BIGINT NOT NULL,
    end_time BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS courses (
    id VARCHAR(20) PRIMARY KEY,
    term_id INT NOT NULL REFERENCES terms(id),
    name VARCHAR(100) NOT NULL,
    course_group VARCHAR(40) NOT NULL DEFAULT '',
    teacher_id VARCHAR(20) REFERENCES users(id),
    teacher_name VARCHAR(80) NOT NULL,
    credits INT NOT NULL CHECK (credits > 0),
    capacity INT NOT NULL CHECK (capacity > 0),
    min_students INT NOT NULL DEFAULT 5 CHECK (min_students >= 0),
    category VARCHAR(80) NOT NULL,
    day_of_week INT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    start_period INT NOT NULL CHECK (start_period > 0),
    end_period INT NOT NULL CHECK (end_period >= start_period),
    location VARCHAR(100) NOT NULL,
    description VARCHAR(500) NOT NULL,
    grading_policy VARCHAR(200) NOT NULL DEFAULT '平时成绩 40% + 期末考核 60%',
    textbook VARCHAR(200) NOT NULL DEFAULT '',
    contact_info VARCHAR(200) NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS study_plans (
    id VARCHAR(36) PRIMARY KEY,
    major VARCHAR(80) NOT NULL,
    grade INT NOT NULL DEFAULT 2024,
    course_group VARCHAR(40) NOT NULL,
    course_name VARCHAR(100) NOT NULL,
    course_type VARCHAR(20) NOT NULL CHECK (course_type IN ('必修', '限选', '任选')),
    credits INT NOT NULL CHECK (credits > 0),
    module VARCHAR(40) NOT NULL DEFAULT '专业教育',
    recommended_term VARCHAR(40) NOT NULL DEFAULT '本学期'
);

CREATE TABLE IF NOT EXISTS study_module_rules (
    major VARCHAR(80) NOT NULL, grade INT NOT NULL, module VARCHAR(40) NOT NULL,
    elective_min INT NOT NULL CHECK (elective_min >= 0), PRIMARY KEY (major, grade, module)
);

CREATE TABLE IF NOT EXISTS completed_courses (
    student_id VARCHAR(20) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_group VARCHAR(40) NOT NULL,
    course_name VARCHAR(100) NOT NULL,
    credits INT NOT NULL CHECK (credits > 0),
    score INT NOT NULL DEFAULT 85,
    term_name VARCHAR(60) NOT NULL DEFAULT '上学期',
    PRIMARY KEY (student_id, course_group)
);

CREATE TABLE IF NOT EXISTS enrollments (
    id VARCHAR(36) PRIMARY KEY,
    student_id VARCHAR(20) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id VARCHAR(20) NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    created_at BIGINT NOT NULL DEFAULT 0,
    UNIQUE (student_id, course_id)
);

CREATE TABLE IF NOT EXISTS favorites (
    student_id VARCHAR(20) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id VARCHAR(20) NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    in_plan BOOLEAN NOT NULL DEFAULT FALSE,
    watch_seat BOOLEAN NOT NULL DEFAULT FALSE,
    created_at BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (student_id, course_id)
);

CREATE TABLE IF NOT EXISTS waitlists (
    id VARCHAR(36) PRIMARY KEY,
    student_id VARCHAR(20) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id VARCHAR(20) NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    created_at BIGINT NOT NULL,
    UNIQUE (student_id, course_id)
);

CREATE TABLE IF NOT EXISTS notifications (
    id VARCHAR(36) PRIMARY KEY,
    user_id VARCHAR(20) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type VARCHAR(30) NOT NULL,
    title VARCHAR(120) NOT NULL,
    content VARCHAR(500) NOT NULL,
    course_id VARCHAR(20) NOT NULL DEFAULT '',
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS capacity_requests (
    id VARCHAR(36) PRIMARY KEY,
    course_id VARCHAR(20) NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    teacher_id VARCHAR(20) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    current_capacity INT NOT NULL,
    requested_capacity INT NOT NULL,
    requested_location VARCHAR(100) NOT NULL DEFAULT '',
    reason VARCHAR(400) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    admin_note VARCHAR(300) NOT NULL DEFAULT '',
    created_at BIGINT NOT NULL,
    reviewed_at BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS course_announcements (
    id VARCHAR(36) PRIMARY KEY,
    course_id VARCHAR(20) NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    teacher_id VARCHAR(20) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title VARCHAR(120) NOT NULL,
    content VARCHAR(500) NOT NULL,
    created_at BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS remember_tokens (
    token_hash VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(20) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    expires_at BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS auth_sessions (
    token_hash VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(20) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    csrf_token VARCHAR(64) NOT NULL,
    expires_at BIGINT NOT NULL,
    remember_hash VARCHAR(64)
);

CREATE TABLE IF NOT EXISTS operation_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    created_at BIGINT NOT NULL,
    operator_id VARCHAR(20) NOT NULL,
    operator_name VARCHAR(80) NOT NULL,
    operator_role VARCHAR(20) NOT NULL,
    action VARCHAR(80) NOT NULL,
    http_method VARCHAR(10) NOT NULL,
    request_uri VARCHAR(255) NOT NULL,
    client_ip VARCHAR(64) NOT NULL,
    status_code INT NOT NULL,
    result VARCHAR(20) NOT NULL,
    duration_ms BIGINT NOT NULL,
    detail VARCHAR(500) NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_courses_teacher ON courses(teacher_id);
CREATE INDEX IF NOT EXISTS idx_courses_group ON courses(course_group);
CREATE INDEX IF NOT EXISTS idx_enrollments_course ON enrollments(course_id);
CREATE INDEX IF NOT EXISTS idx_enrollments_student ON enrollments(student_id);
CREATE INDEX IF NOT EXISTS idx_waitlists_course ON waitlists(course_id, created_at);
CREATE INDEX IF NOT EXISTS idx_notifications_user ON notifications(user_id, is_read, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_logs_created ON operation_logs(created_at DESC);
