-- v4 课堂演示数据。仅用于本项目的示例库，所有语句在调用方的数据迁移事务内执行。
-- 培养方案覆盖四年；开课教学班只描述当前学期，远期培养要求无需同时开班。
MERGE INTO study_plans AS saved
USING (
    SELECT CONCAT('P-', majors.code, '-', cohorts.grade, '-', subject.group_code) AS plan_id,
           majors.major, cohorts.grade, subject.group_code, subject.course_name, subject.nature,
           subject.credits, subject.module_name, CONCAT('第', subject.semester_no, '学期') AS suggested_term,
           legacy.seed_id, legacy.seed_term
    FROM (VALUES
        -- 四个专业共用的课程
        ('*', '通识教育', 'GEN-ETH', '思想道德与法治', '必修', 3, 1),
        ('*', '通识教育', 'GEN-HIS', '中国近现代史纲要', '必修', 3, 2),
        ('*', '通识教育', 'GEN-MAR', '马克思主义基本原理', '必修', 3, 4),
        ('*', '通识教育', 'GEN-MAO', '毛泽东思想和中国特色社会主义理论体系概论', '必修', 3, 5),
        ('*', '通识教育', 'GEN-XI', '习近平新时代中国特色社会主义思想概论', '必修', 3, 6),
        ('*', '通识教育', 'GEN-POL', '形势与政策', '必修', 2, 7),
        ('*', '通识教育', 'GEN-ENG1', '大学英语（一）', '必修', 3, 1),
        ('*', '通识教育', 'GEN-ENG2', '大学英语（二）', '必修', 3, 2),
        ('*', '通识教育', 'GEN-ENG3', '大学英语（三）', '必修', 2, 3),
        ('*', '通识教育', 'GEN-PE1', '大学体育（一）', '必修', 1, 1),
        ('*', '通识教育', 'GEN-PE2', '大学体育（二）', '必修', 1, 2),
        ('*', '通识教育', 'GEN-PE3', '大学体育（三）', '必修', 1, 3),
        ('*', '通识教育', 'GEN-PE4', '大学体育（四）', '必修', 1, 4),
        ('*', '通识教育', 'GEN-HEALTH', '大学生心理健康教育', '必修', 2, 1),
        ('*', '通识教育', 'GEN-LABOR', '劳动教育', '必修', 1, 4),
        ('*', '通识教育', 'GEN-CAREER', '大学生职业发展', '必修', 1, 7),
        ('*', '通识教育', 'GEN-ETY', '工程伦理与学术规范', '必修', 2, 6),
        ('*', '通识教育', 'GEN-UX', '数字人文与交互设计', '任选', 2, 5),
        ('*', '通识教育', 'GEN-MUS', '古典音乐鉴赏', '任选', 2, 4),
        ('*', '通识教育', 'GEN-LIT', '信息检索与文献阅读', '任选', 2, 3),
        ('*', '通识教育', 'GEN-ART', '科学史与技术社会', '任选', 2, 2),
        ('*', '学科基础', 'MAT-CAL1', '高等数学（一）', '必修', 5, 1),
        ('*', '学科基础', 'MAT-CAL2', '高等数学（二）', '必修', 5, 2),
        ('*', '学科基础', 'MAT-LIN', '线性代数', '必修', 3, 2),
        ('*', '学科基础', 'MAT-PROB', '概率论与数理统计', '必修', 3, 3),
        ('*', '学科基础', 'MAT-DISC', '离散数学', '必修', 3, 2),
        ('*', '学科基础', 'PHY-MECH', '大学物理', '必修', 3, 3),
        ('*', '学科基础', 'CS-INTRO', '计算机科学导论', '必修', 2, 1),
        ('*', '学科基础', 'CS-PROG', '程序设计基础', '必修', 4, 1),
        ('*', '学科基础', 'CS-OOP', '面向对象程序设计', '必修', 3, 3),
        ('*', '学科基础', 'CS-DSA', '数据结构与算法', '必修', 4, 3),
        ('*', '学科基础', 'CS-DLOG', '数字逻辑', '必修', 3, 3),
        ('*', '学科基础', 'MAT-NUM', '数值计算方法', '限选', 2, 4),
        ('*', '学科基础', 'MAT-OPT', '运筹学基础', '限选', 2, 5),
        ('*', '专业教育', 'CS-CO', '计算机组成原理', '必修', 4, 4),
        ('*', '专业教育', 'CS-DB', '数据库系统原理', '必修', 4, 4),
        ('*', '专业教育', 'CS-NET', '计算机网络', '必修', 3, 5),
        ('*', '实践教学', 'LAB-TOOLS', '开发工具与协作实训', '必修', 1, 1),
        ('*', '实践教学', 'LAB-PROG', '程序设计课程设计', '必修', 2, 2),
        ('*', '实践教学', 'LAB-ENG', '工程训练', '必修', 2, 4),
        ('*', '实践教学', 'LAB-DSA', '数据结构课程设计', '必修', 2, 3),
        ('*', '实践教学', 'LAB-DB', '数据库课程设计', '必修', 2, 4),
        ('*', '实践教学', 'LAB-TEAM', '工程项目综合实践', '必修', 4, 6),
        ('*', '实践教学', 'LAB-INTERN', '专业实习', '必修', 4, 7),
        ('*', '实践教学', 'LAB-DEGREE', '毕业设计（论文）', '必修', 10, 8),
        ('*', '实践教学', 'LAB-INNOV', '创新创业项目实践', '任选', 2, 6),
        ('*', '实践教学', 'LAB-OPEN', '开源项目实践', '限选', 2, 5),
        -- 软件工程方向课程
        ('SE', '专业教育', 'CS-SE', '软件工程导论', '必修', 3, 3),
        ('SE', '专业教育', 'SE-REQ', '软件需求工程', '必修', 3, 5),
        ('SE', '专业教育', 'SE-MODEL', '软件建模与设计', '必修', 3, 6),
        ('SE', '专业教育', 'CS-WEB', 'Java Web应用开发', '必修', 3, 5),
        ('SE', '专业教育', 'SE-TEST', '软件测试与质量保障', '必修', 3, 6),
        ('SE', '专业教育', 'SE-ARCH', '软件体系结构', '必修', 3, 6),
        ('SE', '专业教育', 'SE-MGMT', '软件项目管理', '必修', 2, 6),
        ('SE', '专业教育', 'SE-ECON', '软件工程经济学', '必修', 2, 7),
        ('SE', '专业教育', 'CS-OS', '操作系统原理', '限选', 4, 5),
        ('SE', '专业教育', 'CS-AI', '人工智能导论', '限选', 3, 5),
        ('SE', '专业教育', 'CS-CLOUD', '云计算与容器技术', '限选', 2, 6),
        ('SE', '专业教育', 'SE-MOBILE', '移动应用开发', '任选', 3, 5),
        ('SE', '专业教育', 'SE-DEVOPS', '持续交付与可靠性工程', '限选', 3, 7),
        ('SE', '实践教学', 'SE-CAP', '软件产品综合设计', '必修', 4, 7),
        ('SE', '实践教学', 'CS-PY', 'Python数据分析', '任选', 2, 4),
        -- 计算机科学与技术方向课程
        ('CS', '专业教育', 'CS-OS', '操作系统原理', '必修', 4, 5),
        ('CS', '专业教育', 'CS-ALG', '算法设计与分析', '必修', 3, 5),
        ('CS', '专业教育', 'CS-COMP', '编译原理', '必修', 4, 5),
        ('CS', '专业教育', 'CS-THEORY', '计算理论', '必修', 3, 5),
        ('CS', '专业教育', 'CS-SE', '软件工程导论', '必修', 3, 5),
        ('CS', '专业教育', 'CS-ARCH', '计算机体系结构', '必修', 3, 6),
        ('CS', '专业教育', 'CS-LANG', '程序设计语言原理', '必修', 3, 6),
        ('CS', '专业教育', 'CS-AI', '人工智能导论', '限选', 3, 5),
        ('CS', '专业教育', 'CS-CLOUD', '云计算与容器技术', '任选', 2, 6),
        ('CS', '专业教育', 'CS-SEC', '网络安全与攻防基础', '限选', 2, 6),
        ('CS', '专业教育', 'CS-DIST', '分布式系统', '限选', 3, 7),
        ('CS', '专业教育', 'CS-GRAPH', '计算机图形学', '任选', 3, 5),
        ('CS', '实践教学', 'CS-CAP', '计算机系统综合设计', '必修', 4, 7),
        ('CS', '实践教学', 'LAB-NET', '计算机网络实验', '限选', 2, 5),
        -- 数据科学与大数据技术方向课程
        ('DS', '专业教育', 'DS-INTRO', '数据工程导论', '必修', 2, 3),
        ('DS', '专业教育', 'DS-STAT', '统计学习方法', '必修', 3, 4),
        ('DS', '专业教育', 'DS-MINE', '数据挖掘', '必修', 3, 5),
        ('DS', '专业教育', 'DS-STORE', '分布式计算与存储', '必修', 4, 6),
        ('DS', '专业教育', 'DS-WH', '数据仓库技术', '必修', 3, 5),
        ('DS', '专业教育', 'DS-VIS', '数据可视化', '必修', 3, 6),
        ('DS', '专业教育', 'DS-GOV', '数据治理', '必修', 2, 7),
        ('DS', '专业教育', 'DS-QUAL', '数据质量工程', '必修', 3, 7),
        ('DS', '专业教育', 'CS-OS', '操作系统原理', '限选', 4, 5),
        ('DS', '专业教育', 'CS-AI', '人工智能导论', '限选', 3, 4),
        ('DS', '专业教育', 'DS-SERIES', '时间序列分析', '限选', 3, 5),
        ('DS', '专业教育', 'CS-CLOUD', '云计算与容器技术', '任选', 2, 6),
        ('DS', '专业教育', 'DS-REC', '推荐系统导论', '任选', 2, 6),
        ('DS', '实践教学', 'DS-CAP', '数据工程综合设计', '必修', 4, 7),
        ('DS', '实践教学', 'CS-PY', 'Python数据分析', '限选', 2, 3),
        -- 人工智能方向课程
        ('AI', '专业教育', 'CS-AI', '人工智能导论', '必修', 3, 3),
        ('AI', '专业教育', 'AI-OPT', '智能优化方法', '必修', 3, 4),
        ('AI', '专业教育', 'AI-ML', '机器学习', '必修', 3, 4),
        ('AI', '专业教育', 'AI-DL', '深度学习', '必修', 4, 5),
        ('AI', '专业教育', 'AI-CV', '计算机视觉', '必修', 3, 5),
        ('AI', '专业教育', 'AI-PAT', '模式识别', '必修', 3, 6),
        ('AI', '专业教育', 'AI-NLP', '自然语言处理', '必修', 3, 6),
        ('AI', '专业教育', 'AI-GOV', '智能系统伦理与治理', '必修', 2, 6),
        ('AI', '专业教育', 'CS-OS', '操作系统原理', '限选', 4, 5),
        ('AI', '专业教育', 'AI-KG', '知识图谱', '限选', 3, 5),
        ('AI', '专业教育', 'AI-RL', '强化学习', '限选', 3, 6),
        ('AI', '专业教育', 'AI-ROBOT', '机器人感知', '任选', 2, 6),
        ('AI', '专业教育', 'CS-SEC', '网络安全与攻防基础', '任选', 2, 7),
        ('AI', '实践教学', 'AI-CAP', '智能系统综合设计', '必修', 4, 7),
        ('AI', '实践教学', 'CS-ML', '机器学习实战', '限选', 3, 5)
    ) AS subject(scope_code, module_name, group_code, course_name, nature, credits, semester_no)
    JOIN (VALUES
        ('SE', '软件工程'), ('CS', '计算机科学与技术'),
        ('DS', '数据科学与大数据技术'), ('AI', '人工智能')
    ) AS majors(code, major) ON subject.scope_code IN ('*', majors.code)
    CROSS JOIN (VALUES 2023, 2024, 2025, 2026) AS cohorts(grade)
    LEFT JOIN (VALUES
        ('SP01', 'SE', 2024, 'CS-DSA', '已修读'),
        ('SP02', 'SE', 2024, 'CS-WEB', '本学期'),
        ('SP03', 'SE', 2024, 'CS-DB', '本学期'),
        ('SP04', 'SE', 2024, 'CS-SE', '本学期'),
        ('SP05', 'SE', 2024, 'CS-OS', '本学期'),
        ('SP06', 'SE', 2024, 'CS-AI', '本学期'),
        ('SP07', 'SE', 2024, 'GEN-UX', '本学期'),
        ('SP08', 'CS', 2023, 'CS-DSA', '已修读'),
        ('SP09', 'CS', 2023, 'CS-OS', '本学期'),
        ('SP10', 'CS', 2023, 'CS-NET', '本学期'),
        ('SP11', 'CS', 2023, 'CS-AI', '本学期'),
        ('SP12', 'CS', 2023, 'CS-CLOUD', '本学期')
    ) AS legacy(seed_id, major_code, grade, group_code, seed_term)
        ON legacy.major_code = majors.code AND legacy.grade = cohorts.grade AND legacy.group_code = subject.group_code
) AS template
ON saved.major = template.major AND saved.grade = template.grade AND saved.course_group = template.group_code
-- 老版将修读状态放进了建议学期。只修正仍与原版完全匹配的 12 条示例行。
WHEN MATCHED AND saved.id = template.seed_id AND saved.course_name = template.course_name
         AND saved.course_type = template.nature AND saved.credits = template.credits
         AND saved.recommended_term = template.seed_term AND saved.module = '专业教育'
    THEN UPDATE SET module = template.module_name, recommended_term = template.suggested_term
WHEN NOT MATCHED AND NOT EXISTS (SELECT 1 FROM study_plans reserved WHERE reserved.id = template.plan_id)
    THEN INSERT (id, major, grade, course_group, course_name, course_type, credits, recommended_term, module)
         VALUES (template.plan_id, template.major, template.grade, template.group_code, template.course_name,
                 template.nature, template.credits, template.suggested_term, template.module_name);

-- 示例口径：每模块的必修课程全部通过，并在该模块的“限选”和“任选”课程中取得最低选修学分。
INSERT INTO study_module_rules (major, grade, module, elective_min)
SELECT programs.major, programs.grade, quotas.module_name, quotas.elective_min
FROM (
    SELECT DISTINCT major, grade FROM study_plans
    WHERE major IN ('软件工程', '计算机科学与技术', '数据科学与大数据技术', '人工智能') AND grade BETWEEN 2023 AND 2026
) AS programs
CROSS JOIN (VALUES ('通识教育', 4), ('学科基础', 2), ('专业教育', 8), ('实践教学', 2)) AS quotas(module_name, elective_min)
WHERE NOT EXISTS (
    SELECT 1 FROM study_module_rules existing
    WHERE existing.major = programs.major AND existing.grade = programs.grade AND existing.module = quotas.module_name
);

-- 为低年级公共课和各专业的实践课配置独立的演示教师。
INSERT INTO users(id, username, name, role, status, department, grade, major, password_hash, created_at)
SELECT t.id, t.username, t.name, 'TEACHER', 'ACTIVE', t.department, 0, t.subject,
       '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=',
       DATEDIFF('MILLISECOND', TIMESTAMP WITH TIME ZONE '1970-01-01 00:00:00+00:00', CURRENT_TIMESTAMP)
FROM (VALUES
    ('T007','teacher07','陈静','外国语学院','大学英语'),
    ('T008','teacher08','周扬','体育教学部','大学体育'),
    ('T009','teacher09','方蕾','理学院','数学与物理'),
    ('T010','teacher10','刘雯','马克思主义学院','思想政治教育'),
    ('T011','teacher11','罗文杰','数据科学系','数据工程'),
    ('T012','teacher12','蔡佳','计算机科学与技术系','计算机系统')
) AS t(id, username, name, department, subject)
WHERE NOT EXISTS (SELECT 1 FROM users u WHERE u.id = t.id OR u.username = t.username);

-- 已使用的班号、教室及教师时段优先保留。教师姓名从已有账号读取，教务调整后不会被覆盖。
INSERT INTO courses (id, term_id, name, course_group, teacher_id, teacher_name, credits, capacity, min_students,
                     category, day_of_week, start_period, end_period, location, description)
SELECT offering.id, 1, offering.course_name, offering.group_code, teacher.id, teacher.name, offering.credits,
       offering.capacity, 5, offering.category, offering.day_no, offering.period_no, offering.period_no + 1,
       offering.room, offering.description
FROM (VALUES
    ('C017', 'CS-INTRO', '计算机科学导论', 'T004', 2, 80, '学科基础', 1, 1, '第一教学楼 B101', '从计算机组成、程序执行和网络通信三个实验入门，适合初次接触计算机专业的学生。'),
    ('C018', 'CS-PROG', '程序设计基础', 'T001', 4, 60, '学科基础', 2, 1, '计算中心 C201', '学习变量、分支、循环、函数与调试，通过机房练习编写完整程序。'),
    ('C019', 'MAT-CAL1', '高等数学（一）', 'T002', 5, 90, '学科基础', 1, 3, '第一教学楼 B108', '讨论极限、一元函数微分和积分，训练工科计算与建模的基本方法。'),
    ('C020', 'GEN-CAREER', '大学生职业发展', 'T006', 1, 60, '公共必修', 3, 7, '人文楼 E203', '结合专业学习经历开展岗位调研，形成个人发展规划并完成交流展示。'),
    ('C021', 'GEN-ETY', '工程伦理与学术规范', 'T006', 2, 60, '公共必修', 2, 1, '人文楼 E201', '通过工程案例学习责任分析、引用规范、实验记录和研究诚信。'),
    ('C022', 'GEN-LIT', '信息检索与文献阅读', 'T006', 2, 50, '通识选修', 1, 5, '图书馆 202', '在图书馆实训室学习主题检索、来源评价、阅读笔记与引文管理。'),
    ('C023', 'LAB-TOOLS', '开发工具与协作实训', 'T004', 1, 48, '开发实践', 5, 5, '计算中心 C206', '使用编辑器、版本管理与问题跟踪工具完成一次小组协作练习。'),
    ('C024', 'LAB-PROG', '程序设计课程设计', 'T001', 2, 45, '开发实践', 4, 5, '计算中心 C201', '将需求拆分为可测试的模块，独立实现一个包含读写、查询和校验的小项目。'),
    ('C025', 'CS-OOP', '面向对象程序设计', 'T001', 3, 50, '学科基础', 1, 3, '软件楼 A209', '围绕对象建模、接口设计和异常处理，通过单元测试验证程序行为。'),
    ('C026', 'MAT-PROB', '概率论与数理统计', 'T005', 3, 70, '学科基础', 1, 5, '第一教学楼 B109', '从随机变量与抽样分布出发，在实验数据中练习估计和假设检验。'),
    ('C027', 'SE-TEST', '软件测试与质量保障', 'T004', 3, 40, '专业核心', 2, 3, '软件楼 A302', '为真实规模的示例项目制定测试计划，执行单元、接口与集成测试。'),
    ('C028', 'DS-VIS', '数据可视化', 'T002', 3, 42, '专业核心', 3, 5, '计算中心 C303', '从数据特征选择图表，使用交互视图解释结果并检验表达的准确性。'),
    ('C029', 'AI-ML', '机器学习', 'T005', 3, 48, '前沿交叉', 2, 1, '创新楼 D206', '从线性模型、树模型到分类评估，完成一组可复现的建模实验。'),
    ('C030', 'CS-DIST', '分布式系统', 'T004', 3, 36, '网络与系统', 5, 1, '软件楼 A304', '分析多节点服务的通信、复制、一致性与故障处理。'),
    ('C031', 'AI-KG', '知识图谱', 'T005', 3, 38, '专业选修', 3, 5, '创新楼 D210', '用实体、关系和图查询组织领域知识，并评估一个小型知识应用。'),
    ('C032', 'SE-MOBILE', '移动应用开发', 'T001', 3, 40, '专业选修', 2, 5, '光电大楼 A306', '围绕移动端界面、数据存储与网络请求实现可测试的应用。'),
    ('C033', 'LAB-NET', '计算机网络实验', 'T003', 2, 38, '开发实践', 5, 3, '计算中心 C301', '通过本地组网、报文观察和故障诊断巩固网络协议与配置知识。'),
    ('C034', 'MAT-DISC', '离散数学', 'T002', 3, 60, '学科基础', 1, 7, '第一教学楼 B209', '学习命题逻辑、集合、关系与图，为算法和计算理论打下基础。'),
    ('C035', 'LAB-TEAM', '工程项目综合实践', 'T004', 4, 32, '开发实践', 3, 1, '软件楼 A301', '跨组完成需求评审、分工实现、集成测试与项目答辩。'),
    ('C036', 'GEN-ART', '科学史与技术社会', 'T006', 2, 52, '通识选修', 3, 3, '人文楼 E202', '以技术在不同时期的使用为线索，讨论科学证据、社会选择与公共沟通。'),
    -- 第 1 学期
    ('C037', 'GEN-ETH', '思想道德与法治', 'T010', 3, 85, '公共必修', 3, 1, '人文楼 E101', '围绕社会责任、职业道德与法治开展案例研讨。'),
    ('C038', 'GEN-ENG1', '大学英语（一）', 'T007', 3, 45, '公共必修', 2, 3, '外语楼 F203', '学习大学英语听说与学术阅读的基础方法。'),
    ('C039', 'GEN-PE1', '大学体育（一）', 'T008', 1, 40, '公共必修', 4, 5, '东区田径场', '开展体能评估、运动防护与基础训练。'),
    ('C040', 'GEN-HEALTH', '大学生心理健康教育', 'T006', 2, 60, '公共必修', 5, 1, '人文楼 E203', '围绕大学适应和同伴沟通进行小组练习。'),
    -- 第 3 学期
    ('C041', 'GEN-ENG3', '大学英语（三）', 'T007', 2, 45, '公共必修', 2, 1, '外语楼 F203', '练习英文文献阅读、摘要写作和学术汇报。'),
    ('C042', 'GEN-PE3', '大学体育（三）', 'T008', 1, 36, '公共必修', 3, 5, '西区体育馆', '通过分组练习和对抗赛掌握球类专项技能。'),
    ('C043', 'PHY-MECH', '大学物理', 'T009', 3, 85, '学科基础', 3, 3, '理学楼 B301', '结合实验数据学习力学、电磁学与波动。'),
    ('C044', 'CS-DLOG', '数字逻辑', 'T012', 3, 55, '学科基础', 2, 3, '实验楼 D202', '进行组合逻辑、时序逻辑和状态机设计。'),
    ('C045', 'LAB-DSA', '数据结构课程设计', 'T002', 2, 40, '开发实践', 4, 5, '计算中心 C305', '完成检索、排序与路径规划的综合程序。'),
    ('C046', 'DS-INTRO', '数据工程导论', 'T011', 2, 50, '专业核心', 5, 3, '软件楼 A210', '实践数据采集、清洗、入库与质量检查。'),
    -- 第 5 学期
    ('C047', 'GEN-MAO', '毛泽东思想和中国特色社会主义理论体系概论', 'T010', 3, 95, '公共必修', 4, 3, '人文楼 E101', '通过专题阅读和小组研讨梳理理论发展脉络。'),
    ('C048', 'MAT-OPT', '运筹学基础', 'T009', 2, 50, '学科基础', 4, 7, '理学楼 B302', '使用线性规划和网络优化求解调度问题。'),
    ('C049', 'LAB-OPEN', '开源项目实践', 'T004', 2, 36, '开发实践', 1, 5, '计算中心 C207', '完成开源项目的需求分析、代码评审与协作。'),
    ('C050', 'SE-REQ', '软件需求工程', 'T001', 3, 45, '专业核心', 4, 1, '软件楼 A208', '练习用户访谈、需求建模与验收条件设计。'),
    ('C051', 'CS-ALG', '算法设计与分析', 'T002', 3, 55, '专业核心', 2, 1, '软件楼 A301', '通过分治、贪心和动态规划分析算法复杂度。'),
    ('C052', 'CS-COMP', '编译原理', 'T012', 4, 48, '专业核心', 1, 3, '实验楼 D203', '实现小型语言的词法分析、语法分析与代码生成。'),
    ('C053', 'CS-THEORY', '计算理论', 'T012', 3, 55, '学科基础', 4, 1, '软件楼 A205', '从自动机到可计算性，讨论计算模型及其边界。'),
    ('C054', 'CS-GRAPH', '计算机图形学', 'T012', 3, 45, '专业选修', 5, 5, '计算中心 C307', '通过实验学习几何变换、光照与场景渲染。'),
    ('C055', 'DS-MINE', '数据挖掘', 'T011', 3, 48, '专业核心', 2, 3, '计算中心 C303', '使用分类、聚类和关联规则分析数据。'),
    ('C056', 'DS-WH', '数据仓库技术', 'T011', 3, 48, '专业核心', 4, 1, '计算中心 C304', '搭建主题数据模型和增量数据处理流程。'),
    ('C057', 'DS-SERIES', '时间序列分析', 'T009', 3, 36, '专业选修', 2, 5, '理学楼 B303', '学习趋势分解、序列预测与误差评估。'),
    ('C058', 'AI-DL', '深度学习', 'T005', 4, 42, '前沿交叉', 1, 3, '创新楼 D301', '用小型实验比较网络结构和训练方法。'),
    ('C059', 'AI-CV', '计算机视觉', 'T005', 3, 42, '前沿交叉', 2, 3, '创新楼 D302', '完成图像特征提取、识别与评价实验。'),
    -- 第 7 学期
    ('C060', 'GEN-POL', '形势与政策', 'T010', 2, 100, '公共必修', 2, 1, '人文楼 E101', '开展时事专题阅读和课堂讨论。'),
    ('C061', 'LAB-INTERN', '专业实习', 'T004', 4, 60, '开发实践', 4, 1, '实训中心 S101', '集中进行实习指导、过程交流和成果答辩。'),
    ('C062', 'SE-ECON', '软件工程经济学', 'T001', 2, 50, '专业核心', 3, 3, '软件楼 A205', '以项目预算测算和成本估算为案例开展练习。'),
    ('C063', 'SE-DEVOPS', '持续交付与可靠性工程', 'T004', 3, 35, '专业选修', 4, 5, '计算中心 C204', '练习构建、发布、运行监测和故障恢复。'),
    ('C064', 'SE-CAP', '软件产品综合设计', 'T001', 4, 36, '开发实践', 5, 3, '实训中心 S201', '团队完成软件产品开发和交付答辩。'),
    ('C065', 'CS-CAP', '计算机系统综合设计', 'T012', 4, 36, '开发实践', 3, 1, '实训中心 S202', '分组完成软硬件协同系统与性能评估。'),
    ('C066', 'DS-GOV', '数据治理', 'T011', 2, 42, '专业核心', 1, 3, '软件楼 A203', '编制数据目录、标准与质量管理方案。'),
    ('C067', 'DS-QUAL', '数据质量工程', 'T011', 3, 42, '专业核心', 2, 5, '软件楼 A203', '实施数据质量度量、监测和修复验证。'),
    ('C068', 'DS-CAP', '数据工程综合设计', 'T011', 4, 36, '开发实践', 3, 3, '实训中心 S203', '搭建数据处理平台，完成数据交付与演示。'),
    ('C069', 'AI-CAP', '智能系统综合设计', 'T005', 4, 36, '开发实践', 3, 1, '实训中心 S204', '完成智能系统原型、模型集成和效果评价。')
) AS offering(id, group_code, course_name, teacher_id, credits, capacity, category, day_no, period_no, room, description)
JOIN users teacher ON teacher.id = offering.teacher_id AND teacher.role = 'TEACHER' AND teacher.status = 'ACTIVE'
    AND teacher.username = CONCAT('teacher', RIGHT(offering.teacher_id, 2))
WHERE NOT EXISTS (SELECT 1 FROM courses existing WHERE existing.id = offering.id)
  AND NOT EXISTS (
      SELECT 1 FROM courses occupied
      WHERE occupied.term_id = 1 AND occupied.day_of_week = offering.day_no
        AND occupied.start_period <= offering.period_no + 1 AND occupied.end_period >= offering.period_no
        AND (occupied.teacher_id = teacher.id OR LOWER(TRIM(occupied.location)) = LOWER(TRIM(offering.room)))
  );

-- 新建新生演示账号时使用固定演示凭据，和已有账号后续修改的密码相互独立。
INSERT INTO users (id, username, name, role, status, department, grade, major, password_hash, created_at)
SELECT 'S013', 'student13', '许星然', 'STUDENT', 'ACTIVE', '光电信息与计算机工程学院', 2026, '计算机科学与技术',
       '120000:c3R1ZGVudC1kZW1vLTAwMSE=:1Ab/OoXcYnLLi9ikXKm1PxvnUcw+05ExZ2fhEsObZew=',
       DATEDIFF('MILLISECOND', TIMESTAMP WITH TIME ZONE '1970-01-01 00:00:00+00:00', CURRENT_TIMESTAMP)
WHERE NOT EXISTS (SELECT 1 FROM users WHERE id = 'S013' OR username = 'student13');
