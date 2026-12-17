-- 仅供本地演示，密码 123456。教师只激活尚未设置密码的初始档案。
SET NAMES utf8mb4;
START TRANSACTION;

INSERT INTO users(id, username, name, role, status, department, grade, major, password_hash, revision, created_at) VALUES
('A001', 'admin', '教务管理员', 'ADMIN', 'ACTIVE', '教务处', 0, '教务管理', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('S001', 'student01', '陈思远', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2024, '软件工程', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('S002', 'student02', '林晓雨', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2023, '计算机科学与技术', '120000:c3R1ZGVudC1kZW1vLTAwMiE=:Tl/p+NUAq5uMRZ59sNmzndpQIa6UpCo8W0pUi1tpGjY=', 0, 1767225600000),
('S003', 'student03', '周宇航', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2024, '数据科学与大数据技术', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('S004', 'student04', '许嘉禾', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2022, '人工智能', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('S005', 'student05', '沈清欢', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2024, '软件工程', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('S006', 'student06', '顾明轩', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2023, '计算机科学与技术', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('S007', 'student07', '唐若溪', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2025, '软件工程', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('S008', 'student08', '陆泽辰', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2023, '数据科学与大数据技术', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('S009', 'student09', '何书瑶', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2024, '人工智能', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('S010', 'student10', '宋景行', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2022, '软件工程', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('S011', 'student11', '苏晚晴', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2024, '计算机科学与技术', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('S012', 'student12', '叶星河', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2025, '人工智能', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('S013', 'student13', '许星然', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2026, '计算机科学与技术', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000)
ON DUPLICATE KEY UPDATE id = id;

UPDATE users SET status='ACTIVE', password_hash='120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew='
WHERE role='TEACHER' AND password_hash='' AND username=CONCAT('teacher', RIGHT(id, 2))
  AND id IN ('T001', 'T002', 'T003', 'T004', 'T005', 'T006', 'T007', 'T008', 'T009', 'T010', 'T011', 'T012');

-- 学生历史已修课程记录（自动过滤/标记已修）
INSERT INTO completed_courses(student_id, course_group, course_name, credits, score, term_name) VALUES
('S001', 'CS-DSA', '数据结构与算法', 4, 92, '2025–2026 学年第二学期'),
('S002', 'CS-DSA', '数据结构与算法', 4, 89, '2025–2026 学年第一学期'),
('S002', 'CS-DB', '数据库系统原理', 4, 94, '2025–2026 学年第二学期'),
('S004', 'CS-DSA', '数据结构与算法', 4, 91, '2024–2025 学年第一学期'),
('S004', 'CS-OS', '操作系统原理', 4, 88, '2025–2026 学年第一学期')
ON DUPLICATE KEY UPDATE student_id = student_id;

-- 丰富的预置选课记录（跨多专业多班级，便于教师查看学生画像、管理员查看满座率与预警）
INSERT INTO enrollments(id, student_id, course_id, created_at) VALUES
('E-INIT-001', 'S002', 'C001', 1767312000000),
('E-INIT-002', 'S003', 'C001', 1767312010000),
('E-INIT-003', 'S005', 'C001', 1767312020000),
('E-INIT-004', 'S006', 'C001', 1767312030000),
('E-INIT-005', 'S009', 'C001', 1767312040000),
('E-INIT-006', 'S011', 'C001', 1767312050000),

('E-INIT-007', 'S002', 'C007', 1767312060000),
('E-INIT-008', 'S003', 'C007', 1767312120000),

('E-INIT-009', 'S004', 'C013', 1767312130000),
('E-INIT-010', 'S008', 'C013', 1767312140000),
('E-INIT-011', 'S009', 'C013', 1767312150000),

('E-INIT-012', 'S003', 'C002', 1767312180000),
('E-INIT-013', 'S005', 'C002', 1767312190000),
('E-INIT-014', 'S008', 'C002', 1767312200000),
('E-INIT-015', 'S011', 'C002', 1767312210000),

('E-INIT-016', 'S004', 'C005', 1767312220000),
('E-INIT-017', 'S005', 'C005', 1767312230000),
('E-INIT-018', 'S010', 'C005', 1767312240000),

('E-INIT-019', 'S006', 'C008', 1767312250000),
('E-INIT-020', 'S010', 'C008', 1767312260000),
('E-INIT-021', 'S002', 'C003', 1767312270000),
('E-INIT-022', 'S006', 'C003', 1767312280000),
('E-INIT-023', 'S008', 'C011', 1767312290000),
('E-INIT-024', 'S011', 'C015', 1767312300000),
('E-INIT-025', 'S005', 'C016', 1767312310000)
ON DUPLICATE KEY UPDATE id = id;

-- 预置收藏、预选课表与余量监听
INSERT INTO favorites(student_id, course_id, in_draft, watch_seat, created_at) VALUES
('S001', 'C001', TRUE, FALSE, 1767312400000),
('S001', 'C002', TRUE, FALSE, 1767312410000),
('S001', 'C007', FALSE, TRUE, 1767312420000)
ON DUPLICATE KEY UPDATE student_id = student_id;

-- 预置一条候补记录与一条教师扩容申请（便于演示审批流程）
INSERT INTO waitlists(id, student_id, course_id, created_at) VALUES
('W-INIT-001', 'S005', 'C007', 1767312500000)
ON DUPLICATE KEY UPDATE id = id;

INSERT INTO capacity_requests(id, course_id, teacher_id, current_capacity, requested_capacity, requested_location, reason, status, admin_note, created_at, reviewed_at) VALUES
('CR-INIT-001', 'C007', 'T003', 2, 10, '创新楼 D205', '当前选课已满且有较多同学关注与候补，申请扩容至 10 人并更换至 D205 研讨室。', 'PENDING', '', 1767312600000, 0)
ON DUPLICATE KEY UPDATE id = id;

INSERT INTO course_announcements(id, course_id, teacher_id, title, content, created_at) VALUES
('AN-INIT-001', 'C001', 'T001', '第一周上课与开发环境准备提醒', '请各位同学在第一周上课前提前安装好 JDK 17 与 Tomcat 10.1，教材与实验指导书将在首堂课统一说明。', 1767312700000)
ON DUPLICATE KEY UPDATE id = id;

INSERT INTO notifications(id, user_id, type, title, content, course_id, is_read, created_at) VALUES
('N-INIT-001', 'S001', 'COURSE_NOTICE', '本学期选课安排', '可在选课大厅查看本年级的开放时间，提前安排意向课程。', '', FALSE, 1767312800000),
('N-INIT-002', 'S002', 'COURSE_NOTICE', '课程公告：Java Web应用开发', '张明远老师发布了新公告：第一周上课前请提前准备好 JDK 17 与 Tomcat 10.1 环境。', 'C001', FALSE, 1767312810000),
('N-INIT-003', 'A001', 'REQUEST_RESULT', '待审批：教师扩容申请', '王建国老师提交了“C007 人工智能导论”的扩容申请（2 → 10 人），请前往扩容审批处理。', 'C007', FALSE, 1767312820000)
ON DUPLICATE KEY UPDATE id = id;

COMMIT;
