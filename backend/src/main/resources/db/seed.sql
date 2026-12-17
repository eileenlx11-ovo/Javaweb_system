-- 演示密码统一为 123456（PBKDF2WithHmacSHA256 哈希存储）
INSERT INTO users(id, username, name, role, status, department, grade, major, password_hash, revision, created_at) VALUES
('A001', 'admin', '教务管理员', 'ADMIN', 'ACTIVE', '教务处', 0, '教务管理', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),

-- 6 位授课教师
('T001', 'teacher01', '张明远', 'TEACHER', 'ACTIVE', '计算机科学与技术系', 0, '软件与Web工程', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('T002', 'teacher02', '李婉清', 'TEACHER', 'ACTIVE', '数据科学与工程系', 0, '数据库与算法', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('T003', 'teacher03', '王建国', 'TEACHER', 'ACTIVE', '网络与信息安全系', 0, '网络与智能系统', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('T004', 'teacher04', '陈志强', 'TEACHER', 'ACTIVE', '软件工程系', 0, '分布式与企业开发', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('T005', 'teacher05', '赵欣怡', 'TEACHER', 'ACTIVE', '人工智能研究院', 0, '机器学习与大模型', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),
('T006', 'teacher06', '刘海涛', 'TEACHER', 'ACTIVE', '通识教育中心', 0, '人文与数字素养', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000),

-- 12 名多专业、多年级学生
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
('S012', 'student12', '叶星河', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2025, '人工智能', '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=', 0, 1767225600000);

INSERT INTO terms(id, name, weeks, credit_limit, selection_start, selection_end) VALUES
(1, '2026–2027 学年第一学期', 16, 18, 1767225600000, 1830297599000);

-- 16 门丰富课程（含同课程不同授课教师平行班、满员热门课、人数不足预警冷门课）
INSERT INTO courses(id, term_id, name, course_group, teacher_id, teacher_name, credits, capacity, min_students, category, day_of_week, start_period, end_period, location, description, grading_policy, textbook, contact_info) VALUES
('C001', 1, 'Java Web应用开发', 'CS-WEB', 'T001', '张明远', 3, 40, 5, '专业核心', 1, 1, 2, '光电大楼 A201', '系统学习服务端 Web 开发、前后端接口协作与企业级分层架构实践。', '实验与大作业 50% + 期末考核 50%', '《Java Web应用开发实战》', '周三 14:00–16:00 光电楼 408 / 课程群 884210'),
('C009', 1, 'Java Web应用开发', 'CS-WEB', 'T004', '陈志强', 3, 35, 5, '专业核心', 3, 3, 4, '第一教学楼 B302', '平行班：侧重微服务接口设计、高并发事务处理与工程项目实战。', '项目实践 60% + 期末考核 40%', '《现代Java Web工程实践》', '周四 15:00–17:00 软件楼 205'),
('C002', 1, '数据库系统原理', 'CS-DB', 'T002', '李婉清', 4, 35, 5, '专业核心', 2, 3, 4, '第一教学楼 B203', '深入掌握关系代数、SQL 查询优化、事务并发控制与数据库设计范式。', '平时作业 20% + 上机实验 30% + 期末闭卷 50%', '《数据库系统概论（第6版）》', '周二课后 B203 / 课程群 732911'),
('C010', 1, '数据库系统原理', 'CS-DB', 'T005', '赵欣怡', 4, 30, 5, '专业核心', 4, 1, 2, '第一教学楼 B205', '平行班：结合索引原理与数据仓库案例讲解关系型数据库核心机制。', '平时 30% + 期末 70%', '《Database System Concepts》', '周四课后 B205'),
('C003', 1, '计算机网络', 'CS-NET', 'T003', '王建国', 3, 45, 5, '专业核心', 3, 1, 2, '光电大楼 A305', '剖析 TCP/IP 协议栈、HTTP/HTTPS 通信机制与网络安全基础。', '实验 30% + 期中 20% + 期末 50%', '《计算机网络：自顶向下方法》', '光电楼 512 办公室'),
('C004', 1, '数据结构与算法', 'CS-DSA', 'T002', '李婉清', 4, 50, 5, '学科基础', 4, 3, 4, '第一教学楼 B201', '系统训练线性表、树、图、动态规划与复杂工程问题的算法设计能力。', 'OJ 刷题 40% + 期末机考 60%', '《数据结构（C++/Java描述）》', '周四 16:00 教研室'),
('C005', 1, '软件工程导论', 'CS-SE', 'T001', '张明远', 3, 30, 5, '专业核心', 5, 1, 2, '光电大楼 A202', '涵盖需求分析、系统建模、测试管理与团队协作软件开发流程。', '团队项目 60% + 个人报告 40%', '《软件工程：实践者的研究方法》', '光电楼 408'),
('C006', 1, 'Python数据分析', 'CS-PY', 'T003', '王建国', 2, 30, 5, '开发实践', 1, 1, 2, '计算中心 C102', '结合真实数据集掌握 Python 数据清洗、统计建模与可视化表达（与 C001 周一 1–2 节冲突）。', '随堂实验 50% + 结课报告 50%', '《利用Python进行数据分析》', '计算中心 C105'),
('C007', 1, '人工智能导论', 'CS-AI', 'T003', '王建国', 3, 2, 2, '前沿交叉', 2, 5, 6, '创新楼 D301', '探索搜索算法、机器学习与大语言模型应用基础（小班精品研讨课，容量 2 人，已满员，支持候补与余量提醒）。', '论文研读 40% + 课程设计 60%', '《人工智能：现代方法》', '创新楼 D306'),
('C011', 1, '人工智能导论', 'CS-AI', 'T005', '赵欣怡', 3, 40, 5, '前沿交叉', 5, 3, 4, '创新楼 D202', '平行班：面向全院本科生，覆盖深度学习、视觉与自然语言处理入门。', '平时实验 40% + 期末考核 60%', '《人工智能导论实战》', '创新楼 D210'),
('C008', 1, '操作系统原理', 'CS-OS', 'T001', '张明远', 4, 40, 5, '专业核心', 3, 5, 6, '第一教学楼 B105', '解析进程调度、虚拟内存管理、文件系统与并发同步原语实现。', '内核实验 40% + 期末笔试 60%', '《操作系统导论（OSTEP）》', '光电楼 408'),
('C012', 1, '云计算与容器技术', 'CS-CLOUD', 'T004', '陈志强', 2, 30, 5, '开发实践', 2, 7, 8, '计算中心 C204', '深入理解 Linux 容器、Docker 编排、自动化部署与云原生架构。', '上机考核 70% + 平时 30%', '《云原生实战》', '软件楼 205'),
('C013', 1, '机器学习实战', 'CS-ML', 'T005', '赵欣怡', 3, 3, 2, '前沿交叉', 4, 5, 6, '创新楼 D305', '手写核心监督与无监督学习算法，完成端到端真实数据建模竞赛（小班满员，适合体验候补）。', '竞赛项目 60% + 平时 40%', '《机器学习》', '创新楼 D210'),
('C014', 1, '网络安全与攻防基础', 'CS-SEC', 'T003', '王建国', 2, 35, 5, '网络与系统', 1, 5, 6, '计算中心 C301', '系统讲解常见 Web 安全漏洞原理、身份认证防护与渗透测试合规实践。', '靶场实验 60% + 期末 40%', '《Web安全深度剖析》', '光电楼 512'),
('C015', 1, '数字人文与交互设计', 'GEN-UX', 'T006', '刘海涛', 2, 50, 5, '通识选修', 5, 5, 6, '人文楼 E101', '从认知心理学与视觉排版出发，训练面向真实用户的界面交互设计思维。', '设计作品集 70% + 课堂展示 30%', '《设计心理学》', '人文楼 E208'),
('C016', 1, '古典音乐鉴赏', 'GEN-MUS', 'T006', '刘海涛', 2, 40, 8, '通识选修', 4, 7, 8, '音乐厅 F102', '赏析巴洛克、古典主义至浪漫主义经典交响与室内乐作品（当前选课人数不足最低开班线，用于管理员预警演示）。', '乐评报告 60% + 考勤 40%', '《西方音乐史略》', '人文楼 E208');

-- 专业培养计划（软件工程 / 计算机科学与技术 / 数据科学 / 人工智能）
INSERT INTO study_plans(id, major, grade, course_group, course_name, course_type, credits, recommended_term) VALUES
('SP01', '软件工程', 2024, 'CS-DSA', '数据结构与算法', '必修', 4, '已修读'),
('SP02', '软件工程', 2024, 'CS-WEB', 'Java Web应用开发', '必修', 3, '本学期'),
('SP03', '软件工程', 2024, 'CS-DB', '数据库系统原理', '必修', 4, '本学期'),
('SP04', '软件工程', 2024, 'CS-SE', '软件工程导论', '必修', 3, '本学期'),
('SP05', '软件工程', 2024, 'CS-OS', '操作系统原理', '限选', 4, '本学期'),
('SP06', '软件工程', 2024, 'CS-AI', '人工智能导论', '限选', 3, '本学期'),
('SP07', '软件工程', 2024, 'GEN-UX', '数字人文与交互设计', '任选', 2, '本学期'),

('SP08', '计算机科学与技术', 2023, 'CS-DSA', '数据结构与算法', '必修', 4, '已修读'),
('SP09', '计算机科学与技术', 2023, 'CS-OS', '操作系统原理', '必修', 4, '本学期'),
('SP10', '计算机科学与技术', 2023, 'CS-NET', '计算机网络', '必修', 3, '本学期'),
('SP11', '计算机科学与技术', 2023, 'CS-AI', '人工智能导论', '限选', 3, '本学期'),
('SP12', '计算机科学与技术', 2023, 'CS-CLOUD', '云计算与容器技术', '任选', 2, '本学期');

-- 学生历史已修课程记录（自动过滤/标记已修）
INSERT INTO completed_courses(student_id, course_group, course_name, credits, score, term_name) VALUES
('S001', 'CS-DSA', '数据结构与算法', 4, 92, '2025–2026 学年第二学期'),
('S002', 'CS-DSA', '数据结构与算法', 4, 89, '2025–2026 学年第一学期'),
('S002', 'CS-DB', '数据库系统原理', 4, 94, '2025–2026 学年第二学期'),
('S004', 'CS-DSA', '数据结构与算法', 4, 91, '2024–2025 学年第一学期'),
('S004', 'CS-OS', '操作系统原理', 4, 88, '2025–2026 学年第一学期');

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
('E-INIT-025', 'S005', 'C016', 1767312310000);

-- 预置收藏、预选课表与余量监听
INSERT INTO favorites(student_id, course_id, in_plan, watch_seat, created_at) VALUES
('S001', 'C001', TRUE, FALSE, 1767312400000),
('S001', 'C002', TRUE, FALSE, 1767312410000),
('S001', 'C007', FALSE, TRUE, 1767312420000);

-- 预置一条候补记录与一条教师扩容申请（便于演示审批流程）
INSERT INTO waitlists(id, student_id, course_id, created_at) VALUES
('W-INIT-001', 'S005', 'C007', 1767312500000);

INSERT INTO capacity_requests(id, course_id, teacher_id, current_capacity, requested_capacity, requested_location, reason, status, admin_note, created_at, reviewed_at) VALUES
('CR-INIT-001', 'C007', 'T003', 2, 10, '创新楼 D205', '当前选课已满且有较多同学关注与候补，申请扩容至 10 人并更换至 D205 研讨室。', 'PENDING', '', 1767312600000, 0);

INSERT INTO course_announcements(id, course_id, teacher_id, title, content, created_at) VALUES
('AN-INIT-001', 'C001', 'T001', '第一周上课与开发环境准备提醒', '请各位同学在第一周上课前提前安装好 JDK 17 与 Tomcat 9，教材与实验指导书将在首堂课统一说明。', 1767312700000);

INSERT INTO notifications(id, user_id, type, title, content, course_id, is_read, created_at) VALUES
('N-INIT-001', 'S001', 'COURSE_NOTICE', '本学期选课安排', '可在选课大厅查看本年级的开放时间，提前安排意向课程。', '', FALSE, 1767312800000),
('N-INIT-002', 'S002', 'COURSE_NOTICE', '课程公告：Java Web应用开发', '张明远老师发布了新公告：第一周上课前请提前准备好 JDK 17 与 Tomcat 9 环境。', 'C001', FALSE, 1767312810000),
('N-INIT-003', 'A001', 'REQUEST_RESULT', '待审批：教师扩容申请', '王建国老师提交了“C007 人工智能导论”的扩容申请（2 → 10 人），请前往扩容审批处理。', 'C007', FALSE, 1767312820000);
