-- MySQL 8.0.19+，在选定的空数据库内执行。重复运行不会改变已有表结构。
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS users (
    id VARCHAR(20) COLLATE utf8mb4_bin PRIMARY KEY,
    username VARCHAR(80) COLLATE utf8mb4_bin NOT NULL UNIQUE,
    name VARCHAR(80) NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('ADMIN', 'TEACHER', 'STUDENT')),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    department VARCHAR(80) NOT NULL DEFAULT '',
    grade INT NOT NULL DEFAULT 2024,
    major VARCHAR(80) NOT NULL DEFAULT '',
    password_hash VARCHAR(250) COLLATE utf8mb4_bin NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    created_at BIGINT NOT NULL DEFAULT 0,
    INDEX idx_admin (role, status, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS terms (
    id INT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    weeks INT NOT NULL CHECK (weeks BETWEEN 1 AND 30),
    credit_limit INT NOT NULL CHECK (credit_limit BETWEEN 1 AND 60),
    selection_start BIGINT NOT NULL,
    selection_end BIGINT NOT NULL,
    CHECK (id = 1),
    CHECK (selection_end > selection_start)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS selection_batches (
    id VARCHAR(36) COLLATE utf8mb4_bin PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    target_grade INT NOT NULL DEFAULT 0,
    target_major VARCHAR(80) NOT NULL DEFAULT '',
    start_time BIGINT NOT NULL,
    end_time BIGINT NOT NULL,
    CHECK (end_time > start_time),
    INDEX idx_batch_time (start_time, end_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS courses (
    id VARCHAR(20) COLLATE utf8mb4_bin PRIMARY KEY,
    term_id INT NOT NULL,
    name VARCHAR(100) NOT NULL,
    course_group VARCHAR(40) COLLATE utf8mb4_bin NOT NULL DEFAULT '',
    teacher_id VARCHAR(20) COLLATE utf8mb4_bin,
    teacher_name VARCHAR(80) NOT NULL,
    credits INT NOT NULL CHECK (credits BETWEEN 1 AND 12),
    capacity INT NOT NULL CHECK (capacity BETWEEN 1 AND 500),
    min_students INT NOT NULL DEFAULT 5 CHECK (min_students >= 0),
    category VARCHAR(80) NOT NULL,
    day_of_week INT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    start_period INT NOT NULL CHECK (start_period > 0),
    end_period INT NOT NULL,
    CHECK (end_period BETWEEN start_period AND 12),
    location VARCHAR(100) NOT NULL,
    description VARCHAR(500) NOT NULL,
    grading_policy VARCHAR(200) NOT NULL DEFAULT '平时成绩 40% + 期末考核 60%',
    textbook VARCHAR(200) NOT NULL DEFAULT '',
    contact_info VARCHAR(200) NOT NULL DEFAULT '',
    FOREIGN KEY (term_id) REFERENCES terms(id) ON DELETE CASCADE,
    FOREIGN KEY (teacher_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_courses_teacher (teacher_id),
    INDEX idx_courses_group (course_group),
    INDEX idx_room (day_of_week, location, start_period)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS study_plans (
    id VARCHAR(36) COLLATE utf8mb4_bin PRIMARY KEY,
    major VARCHAR(80) NOT NULL,
    grade INT NOT NULL DEFAULT 2024,
    course_group VARCHAR(40) COLLATE utf8mb4_bin NOT NULL,
    course_name VARCHAR(100) NOT NULL,
    course_type VARCHAR(20) NOT NULL CHECK (course_type IN ('必修', '限选', '任选')),
    credits INT NOT NULL CHECK (credits > 0),
    module VARCHAR(40) NOT NULL DEFAULT '专业教育',
    recommended_term VARCHAR(40) NOT NULL DEFAULT '本学期',
    UNIQUE (major, grade, course_group)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS study_module_rules (
    major VARCHAR(80) NOT NULL, grade INT NOT NULL, module VARCHAR(40) NOT NULL,
    elective_min INT NOT NULL CHECK (elective_min >= 0), PRIMARY KEY (major, grade, module)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS completed_courses (
    student_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    course_group VARCHAR(40) COLLATE utf8mb4_bin NOT NULL,
    course_name VARCHAR(100) NOT NULL,
    credits INT NOT NULL CHECK (credits > 0),
    score INT NOT NULL DEFAULT 85,
    term_name VARCHAR(60) NOT NULL DEFAULT '上学期',
    PRIMARY KEY (student_id, course_group),
    FOREIGN KEY (student_id) REFERENCES users(id) ON DELETE CASCADE,
    CHECK (score BETWEEN 0 AND 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS enrollments (
    id VARCHAR(36) COLLATE utf8mb4_bin PRIMARY KEY,
    student_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    course_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    created_at BIGINT NOT NULL DEFAULT 0,
    UNIQUE (student_id, course_id),
    FOREIGN KEY (student_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE,
    INDEX idx_enrollments_course (course_id),
    INDEX idx_enrollments_student (student_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS favorites (
    student_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    course_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    in_draft BOOLEAN NOT NULL DEFAULT FALSE,
    watch_seat BOOLEAN NOT NULL DEFAULT FALSE,
    created_at BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (student_id, course_id),
    FOREIGN KEY (student_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS waitlists (
    id VARCHAR(36) COLLATE utf8mb4_bin PRIMARY KEY,
    student_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    course_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    created_at BIGINT NOT NULL,
    UNIQUE (student_id, course_id),
    FOREIGN KEY (student_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE,
    INDEX idx_waitlists_course (course_id, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS notifications (
    id VARCHAR(36) COLLATE utf8mb4_bin PRIMARY KEY,
    user_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    type VARCHAR(30) NOT NULL,
    title VARCHAR(120) NOT NULL,
    content VARCHAR(800) NOT NULL,
    course_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL DEFAULT '',
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at BIGINT NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_notifications_user (user_id, is_read, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS capacity_requests (
    id VARCHAR(36) COLLATE utf8mb4_bin PRIMARY KEY,
    course_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    teacher_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    current_capacity INT NOT NULL,
    requested_capacity INT NOT NULL,
    requested_location VARCHAR(100) NOT NULL DEFAULT '',
    reason VARCHAR(400) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    admin_note VARCHAR(300) NOT NULL DEFAULT '',
    created_at BIGINT NOT NULL,
    reviewed_at BIGINT NOT NULL DEFAULT 0,
    FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE,
    FOREIGN KEY (teacher_id) REFERENCES users(id) ON DELETE CASCADE,
    CHECK (requested_capacity BETWEEN current_capacity AND 500)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS course_announcements (
    id VARCHAR(36) COLLATE utf8mb4_bin PRIMARY KEY,
    course_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    teacher_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    title VARCHAR(120) NOT NULL,
    content VARCHAR(500) NOT NULL,
    created_at BIGINT NOT NULL,
    FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE,
    FOREIGN KEY (teacher_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS remember_tokens (
    token_hash VARCHAR(64) COLLATE utf8mb4_bin PRIMARY KEY,
    user_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    expires_at BIGINT NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_remember_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS auth_sessions (
    token_hash VARCHAR(64) COLLATE utf8mb4_bin PRIMARY KEY,
    user_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    csrf_token VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    expires_at BIGINT NOT NULL,
    remember_hash VARCHAR(64) COLLATE utf8mb4_bin,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_session_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS operation_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    created_at BIGINT NOT NULL,
    operator_id VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    operator_name VARCHAR(80) NOT NULL,
    operator_role VARCHAR(20) NOT NULL,
    action VARCHAR(80) NOT NULL,
    http_method VARCHAR(10) NOT NULL,
    request_uri VARCHAR(255) NOT NULL,
    client_ip VARCHAR(64) NOT NULL,
    status_code INT NOT NULL,
    result VARCHAR(20) NOT NULL,
    duration_ms BIGINT NOT NULL,
    detail VARCHAR(500) NOT NULL,
    INDEX idx_logs_created (created_at DESC),
    CHECK (result IN ('SUCCESS','DENIED','FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
