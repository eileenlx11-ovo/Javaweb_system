package edu.demo.service;

import edu.demo.dao.*;
import edu.demo.model.*;
import java.util.*;
import static edu.demo.service.SelectionRules.*;
import static edu.demo.model.Term.CURRENT_TERM_ID;

public final class AdminService {
    private final Transactions db;
    private final UserDao userDao;
    private final SessionDao sessionDao;
    private final TermDao termDao;
    private final BatchDao batchDao;
    private final CourseDao courseDao;
    private final EnrollmentDao enrollmentDao;
    private final WaitlistDao waitlistDao;
    private final NotificationDao notificationDao;
    private final TeacherActionDao teacherActionDao;
    private final OperationLogDao operationLogDao;
    private final EnrollmentService enrollments;
    private final SelectionRules rules;

    public AdminService(Transactions db, UserDao userDao, SessionDao sessionDao,
                        TermDao termDao, BatchDao batchDao, CourseDao courseDao,
                        EnrollmentDao enrollmentDao, WaitlistDao waitlistDao, NotificationDao notificationDao,
                        TeacherActionDao teacherActionDao, OperationLogDao operationLogDao, EnrollmentService enrollments,
                        SelectionRules rules) {
        this.db = db;
        this.userDao = userDao;
        this.sessionDao = sessionDao;
        this.termDao = termDao;
        this.batchDao = batchDao;
        this.courseDao = courseDao;
        this.enrollmentDao = enrollmentDao;
        this.waitlistDao = waitlistDao;
        this.notificationDao = notificationDao;
        this.teacherActionDao = teacherActionDao;
        this.operationLogDao = operationLogDao;
        this.enrollments = enrollments;
        this.rules = rules;
    }

    public Map<String, Object> adminStats() {
        return db.read(() -> {
            Term term = termDao.getCurrentTerm();
            long teacherCount = userDao.countByRole("TEACHER");
            long studentCount = userDao.countByRole("STUDENT");
            long courseCount = courseDao.countAll();
            long enrollmentCount = enrollmentDao.countAll();
            long waitlistCount = waitlistDao.countAll();
            long deniedLogCount = operationLogDao.countByResult("DENIED");
            long pendingReqCount = teacherActionDao.countPendingRequests();

            List<Course> courses = courseDao.search("", "");
            Map<String, Integer> enrolledMap = enrollmentDao.countGroupedByCourse();
            Map<String, Integer> waitMap = waitlistDao.countGroupedByCourse();
            int totalCap = 0;
            List<Map<String, Object>> courseRates = new ArrayList<>();
            List<Map<String, Object>> hotCourses = new ArrayList<>();
            List<Map<String, Object>> coldCourses = new ArrayList<>();

            for (Course course : courses) {
                int enrolled = enrolledMap.getOrDefault(course.id(), 0);
                int waitCnt = waitMap.getOrDefault(course.id(), 0);
                totalCap += course.capacity();
                int rate = course.capacity() == 0 ? 0 : (int) Math.round(enrolled * 100.0 / course.capacity());
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("id", course.id());
                r.put("name", course.name());
                r.put("teacher", course.teacher());
                r.put("enrolled", enrolled);
                r.put("capacity", course.capacity());
                r.put("minStudents", course.minStudents());
                r.put("waitlistCount", waitCnt);
                r.put("rate", rate);
                courseRates.add(r);
                if (enrolled >= course.capacity() || waitCnt > 0) hotCourses.add(r);
                if (enrolled < course.minStudents()) coldCourses.add(r);
            }
            List<OperationLog> recentLogs = operationLogDao.search("", "", "", "", 8);

            Map<String, Object> overview = new LinkedHashMap<>();
            overview.put("teacherCount", teacherCount);
            overview.put("studentCount", studentCount);
            overview.put("courseCount", courseCount);
            overview.put("enrollmentCount", enrollmentCount);
            overview.put("waitlistCount", waitlistCount);
            overview.put("totalCapacity", totalCap);
            overview.put("fillRate", totalCap == 0 ? 0 : Math.round(enrollmentCount * 100.0 / totalCap));
            overview.put("deniedLogCount", deniedLogCount);
            overview.put("pendingRequests", pendingReqCount);
            overview.put("selectionOpen", term.isOpenAt(System.currentTimeMillis()));

            return Map.of(
                    "term", term,
                    "overview", overview,
                    "courseRates", courseRates,
                    "hotCourses", hotCourses,
                    "coldCourses", coldCourses,
                    "recentLogs", recentLogs
            );
        });
    }

    public Map<String,Object> adminListUsers(String role, String status, String q) {
        return db.read(() -> Map.of("items",userDao.search(role,status,q),"activeAdminCount",userDao.countActiveAdmins()));
    }

    public User adminCreateUser(String id, String username, String name, String role,
                                String department, int grade, String major, String password) {
        if (!Set.of("STUDENT", "TEACHER").contains(role)) {
            throw new ApiException(400, "invalid_role", "仅支持新增学生或教师账号。");
        }
        if (!PasswordUtil.validNewPassword(password)) {
            throw new ApiException(400, "weak_password", PasswordUtil.passwordHint());
        }
        return db.write(() -> {
            userDao.reserveLogins(List.of(id, username));
            if (userDao.loginExists(id)) throw new ApiException(409, "duplicate_id", "编号 " + id + " 已被用作学工号或用户名。");
            if (!id.equals(username) && userDao.loginExists(username))
                throw new ApiException(409, "duplicate_username", "用户名 " + username + " 已被用作学工号或用户名。");
            User user = new User(id, username, name, role, "ACTIVE", department, grade, major, System.currentTimeMillis());
            userDao.insert(user, PasswordUtil.hashPassword(password));
            return user;
        });
    }

    public User adminUpdateUser(String operatorId, String id, String name, String role, String status,
                                String department, int grade, String major, String resetPassword) {
        if (!Set.of("ADMIN", "TEACHER", "STUDENT").contains(role)) throw new ApiException(400, "invalid_role", "无效的用户角色。");
        if (!Set.of("ACTIVE", "DISABLED").contains(status)) throw new ApiException(400, "invalid_status", "无效的账号状态。");

        return db.write(() -> {
            if ("TEACHER".equals(role)) {
                courseDao.reserveSchedule();
                courseDao.findByTeacherId(id).stream().map(Course::id).sorted().forEach(courseDao::findByIdForUpdate);
            }
            User existing = lockAccount(id);
            if (existing == null) throw new ApiException(404, "user_missing", "用户不存在。");
            validateAdminChange(operatorId, existing, role, status);
            userDao.update(id, name, role, status, department, grade, major);
            if ("TEACHER".equals(role)) courseDao.syncTeacherName(id, name);
            if (resetPassword != null && !resetPassword.isBlank()) {
                if (!PasswordUtil.validNewPassword(resetPassword)) throw new ApiException(400, "weak_password", PasswordUtil.passwordHint());
                userDao.updatePasswordHash(id, PasswordUtil.hashPassword(resetPassword));
            }
            if ("DISABLED".equals(status) || (resetPassword != null && !resetPassword.isBlank()))
                sessionDao.deleteAllByUserId(id);
            return userDao.findById(id);
        });
    }

    private User lockAccount(String id) {
        User previous = userDao.findById(id);
        if (previous != null && previous.isAdmin()) userDao.lockActiveAdmins();
        userDao.getRevision(id, true);
        return userDao.findById(id);
    }

    private void validateAdminChange(String operatorId, User existing, String role, String status) {
        if ("ADMIN".equals(existing.role()) && existing.isActive()
                && (!"ADMIN".equals(role) || !"ACTIVE".equals(status)) && userDao.countActiveAdmins() <= 1) {
            throw new ApiException(409, "last_active_admin", "系统须保留一名启用的管理员。");
        }
        if (operatorId.equals(existing.id()) && "DISABLED".equals(status)) {
            throw new ApiException(400, "cannot_disable_self", "不能禁用当前正在使用的管理员账号。");
        }
    }

    public User adminSetUserStatus(String operatorId, String id, String status) {
        if (!Set.of("ACTIVE", "DISABLED").contains(status)) throw new ApiException(400, "invalid_status", "状态必须为 ACTIVE 或 DISABLED。");
        return db.write(() -> {
            User existing = lockAccount(id);
            if (existing == null) throw new ApiException(404,"user_missing","用户不存在。");
            validateAdminChange(operatorId, existing, existing.role(), status);
            userDao.updateStatus(id, status);
            if ("DISABLED".equals(status)) sessionDao.deleteAllByUserId(id);
            return userDao.findById(id);
        });
    }

    public Map<String, Object> adminListCourses(String q) {
        return db.read(() -> {
            List<Course> courses = courseDao.search(q, "");
            Map<String, Integer> enrolled = enrollmentDao.countGroupedByCourse();
            Map<String, Integer> waitlists = waitlistDao.countGroupedByCourse();
            List<User> teachers = userDao.findTeachers();
            List<CourseView> items = new ArrayList<>();
            for (Course course : courses) {
                items.add(CourseView.summary(course, enrolled.getOrDefault(course.id(), 0),
                        waitlists.getOrDefault(course.id(), 0)));
            }
            return Map.of("items", items, "teachers", teachers);
        });
    }

    /** 排课资源冲突检测：同一教师或同一教室不能在同一时间重叠排课。 */
    private void assertNoScheduleConflict(String teacherId, String teacherName,
                                          String location, int day, int startPeriod, int endPeriod,
                                          String excludeCourseId) {
        List<Course> teacherClash = courseDao.findOverlappingByTeacher(teacherId, day, startPeriod, endPeriod, excludeCourseId);
        if (!teacherClash.isEmpty()) {
            Course clash = teacherClash.get(0);
            throw new ApiException(409, "schedule_conflict",
                    "排课冲突：授课教师 " + teacherName + " 在该时段已有课程“" + clash.id() + " " + clash.name() + "”。");
        }
        List<Course> roomClash = courseDao.findOverlappingByLocation(location, day, startPeriod, endPeriod, excludeCourseId);
        if (!roomClash.isEmpty()) {
            Course clash = roomClash.get(0);
            throw new ApiException(409, "schedule_conflict",
                    "排课冲突：教室“" + location + "”在该时段已被课程“" + clash.id() + " " + clash.name() + "”占用。");
        }
    }

    public Course adminCreateCourse(String id, String name, String courseGroup, String teacherId,
                                    int credits, int capacity, int minStudents, String category,
                                    int day, int startPeriod, int endPeriod, String location, String description) {
        validateCourseFields(credits, capacity, day, startPeriod, endPeriod);
        return db.write(() -> {
            courseDao.reserveSchedule();
            if (courseDao.findById(id) != null) throw new ApiException(409, "duplicate_course", "课程编号 " + id + " 已存在。");
            User teacher = userDao.findById(teacherId);
            if (teacher == null || !teacher.isTeacher()) throw new ApiException(400, "invalid_teacher", "指定的授课教师不存在。");
            assertNoScheduleConflict(teacher.id(), teacher.name(), location, day, startPeriod, endPeriod, "");
            Course course = new Course(id, CURRENT_TERM_ID, name, courseGroup, teacher.id(), teacher.name(), credits, capacity,
                    Math.max(0, minStudents), category, day, startPeriod, endPeriod, location, description,
                    "平时成绩 40% + 期末考核 60%", "", "");
            courseDao.insert(course);
            return course;
        });
    }

    public Course adminUpdateCourse(String id, String name, String courseGroup, String teacherId,
                                    int credits, int capacity, int minStudents, String category,
                                    int day, int startPeriod, int endPeriod, String location, String description) {
        validateCourseFields(credits, capacity, day, startPeriod, endPeriod);
        return db.write(() -> {
            courseDao.reserveSchedule();
            Course existing = enrollments.lockForCourseChange(id);
            if (existing == null) throw new ApiException(404, "course_missing", "课程不存在。");
            long enrolled = enrollmentDao.countByCourseId(id);
            if (capacity < enrolled) throw new ApiException(409, "capacity_below_enrolled", "课程容量不能小于当前已选人数（" + enrolled + " 人）。");
            User teacher = userDao.findById(teacherId);
            if (teacher == null || !teacher.isTeacher()) throw new ApiException(400, "invalid_teacher", "指定的授课教师不存在。");
            assertNoScheduleConflict(teacher.id(), teacher.name(), location, day, startPeriod, endPeriod, id);

            Course updated = new Course(id, existing.termId(), name, courseGroup == null ? existing.courseGroup() : courseGroup, teacher.id(), teacher.name(), credits, capacity,
                    minStudents < 0 ? existing.minStudents() : minStudents, category, day, startPeriod, endPeriod, location, description,
                    existing.gradingPolicy(), existing.textbook(), existing.contactInfo());
            if (!updated.courseGroup().isBlank() && !updated.courseGroup().equals(existing.courseGroup())
                    && courseDao.wouldDuplicateSubject(updated))
                throw new ApiException(409, "subject_conflict", "合并后有学生会重复选中同一门课，请先核对已选和预选名单。");
            boolean scheduleChanged = day != existing.day() || startPeriod != existing.startPeriod() || endPeriod != existing.endPeriod();
            if (enrolled > 0 && scheduleChanged) {
                String other = enrollmentDao.conflictingCourse(updated);
                if (other != null) throw new ApiException(409, "schedule_conflict",
                        "已有学生同时选修“" + id + " " + name + "”和“" + other + "”，调课后上课时间冲突。");
            }
            if (enrolled > 0 && credits > existing.credits()) {
                int after = enrollmentDao.highestCreditTotal(existing.termId(), id) + credits - existing.credits();
                if (after > termDao.getCurrentTerm().creditLimit()) {
                    throw new ApiException(409, "credit_limit", "提高学分会使已选学生超过学期学分上限。");
                }
            }
            courseDao.update(updated);
            if (!updated.equals(existing)) userDao.incrementRevisionsForCourse(id);
            if (capacity > existing.capacity()) {
                Term term = termDao.getCurrentTerm();
                long now = System.currentTimeMillis();
                while (enrollmentDao.countByCourseId(id) < capacity && enrollments.onSeatFreed(id, term, now)) {
                    // keep promoting
                }
            }
            return updated;
        });
    }

    public void adminDeleteCourse(String id) {
        db.write(() -> {
            courseDao.findByIdForUpdate(id);
            if (enrollmentDao.countByCourseId(id)>0)
                throw new ApiException(409,"course_in_use","课程已有选课记录，请先核对并办理学生调剂。");
            if (courseDao.deleteById(id) == 0) throw new ApiException(404, "course_missing", "课程不存在。");
            return null;
        });
    }

    public Map<String, Object> adminCourseRoster(String courseId) {
        return db.read(() -> {
            Course course = courseDao.findById(courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            List<CourseRosterStudent> students = enrollmentDao.findRosterByCourseId(courseId);
            List<WaitlistEntry> waitlists = waitlistDao.findByCourseId(courseId);
            return Map.of("course", course, "enrolledCount", students.size(),
                    "students", students, "waitlistCount", waitlists.size());
        });
    }

    /** 管理员审批教师扩容/换教室申请（通过后自动扩容、换教室并触发候补递补）。 */
    public List<CapacityRequest> adminListCapacityRequests(String status) {
        return db.read(() -> teacherActionDao.findAllRequests(status));
    }

    public CapacityRequest adminReviewCapacityRequest(String requestId, String decision, String adminNote) {
        if (!Set.of("APPROVED", "REJECTED").contains(decision)) {
            throw new ApiException(400, "invalid_decision", "审批结果必须为 APPROVED 或 REJECTED。");
        }
        if ("REJECTED".equals(decision) && (adminNote == null || adminNote.isBlank()))
            throw new ApiException(400,"reason_required","请填写驳回原因。");
        return db.write(() -> {
            CapacityRequest initial = teacherActionDao.findRequestById(requestId);
            if (initial == null) throw new ApiException(404, "request_missing", "扩容申请不存在。");
            if ("APPROVED".equals(decision) && !initial.requestedLocation().isBlank()) courseDao.reserveSchedule();
            Course course = enrollments.lockForCourseChange(initial.courseId());
            CapacityRequest req = teacherActionDao.findRequestById(requestId);
            if (req == null) throw new ApiException(404, "request_missing", "扩容申请不存在。");
            if (!"PENDING".equals(req.status())) throw new ApiException(409, "already_reviewed", "该申请已审批过。");
            long now = System.currentTimeMillis();
            if ("APPROVED".equals(decision)) {
                if (course == null) throw new ApiException(404, "course_missing", "关联课程已不存在。");
                if (req.currentCapacity() != course.capacity() || req.requestedCapacity() < enrollmentDao.countByCourseId(course.id()))
                    throw new ApiException(409,"capacity_changed","申请提交后课程容量已改变，请核对并重新提交申请。");
                if (req.requestedLocation() != null && !req.requestedLocation().isBlank()
                        && !req.requestedLocation().equalsIgnoreCase(course.location())) {
                    List<Course> roomClash = courseDao.findOverlappingByLocation(req.requestedLocation(), course.day(), course.startPeriod(), course.endPeriod(), course.id());
                    if (!roomClash.isEmpty()) {
                        throw new ApiException(409, "schedule_conflict", "申请更换的教室在该时段已被“" + roomClash.get(0).name() + "”占用。");
                    }
                }
                courseDao.updateCapacityAndLocation(course.id(), req.requestedCapacity(), req.requestedLocation());
                userDao.incrementRevisionsForCourse(course.id());
                Term term = termDao.getCurrentTerm();
                while (req.requestedCapacity() > course.capacity()
                        && enrollmentDao.countByCourseId(course.id()) < req.requestedCapacity()
                        && enrollments.onSeatFreed(course.id(), term, now)) {
                    // auto-promote waitlisted students
                }
            }
            if (teacherActionDao.reviewRequest(requestId, decision, adminNote == null ? "" : adminNote, now) != 1)
                throw new ApiException(409, "already_reviewed", "该申请已审批过。");
            boolean roomOnly = req.currentCapacity() == req.requestedCapacity();
            String requestType = roomOnly ? "换教室申请" : "扩容申请";
            String requestedChange = roomOnly ? req.requestedLocation() : "目标容量 " + req.requestedCapacity() + " 人";
            notificationDao.insert(new Notification(
                    UUID.randomUUID().toString(), req.teacherId(), "REQUEST_RESULT",
                    requestType + "已" + ("APPROVED".equals(decision) ? "通过" : "驳回"),
                    "您提交的“" + req.courseName() + "”" + requestType + "（" + requestedChange + "）已处理。"
                            + (adminNote != null && !adminNote.isBlank() ? " 备注：" + adminNote : ""),
                    req.courseId(), false, now
            ));
            return teacherActionDao.findRequestById(requestId);
        });
    }

    /** 管理员分年级/分批次时间窗配置。 */
    public List<SelectionBatch> adminListBatches() {
        return db.read(batchDao::findAll);
    }

    public SelectionBatch adminSaveBatch(String id, String name, int targetGrade, String targetMajor,
                                         long startTime, long endTime) {
        if (endTime <= startTime) throw new ApiException(400, "invalid_window", "批次结束时间必须晚于开始时间。");
        return db.write(() -> {
            termDao.shareRules();
            boolean isNew = (id == null || id.isBlank());
            Term term = termDao.getCurrentTerm();
            if (startTime < term.selectionStart() || endTime > term.selectionEnd())
                throw new ApiException(400,"batch_outside_term","批次时间须在学期的全局选课时段内。");
            if (targetGrade != 0 && !AcademicCalendar.activeGrade(targetGrade,term))
                throw new ApiException(400,"inactive_grade","请选择本学期在校的本科年级。");
            if (targetGrade != 0 && (targetMajor == null || targetMajor.isBlank())) {
                batchDao.reserveGradeWindow();
                for (SelectionBatch other : batchDao.findAll()) {
                    if (other.id().equals(id) || other.targetGrade()==0 || !other.targetMajor().isBlank()) continue;
                    if (startTime <= other.endTime() && endTime >= other.startTime())
                        throw new ApiException(409,"batch_overlap","该时段与“" + other.name() + "”重叠，请调整错峰时间。");
                }
            }
            String bid = isNew ? "B" + UUID.randomUUID().toString().substring(0, 6).toUpperCase() : id;
            SelectionBatch batch = new SelectionBatch(bid, name, targetGrade, targetMajor == null ? "" : targetMajor, startTime, endTime);
            if (isNew) batchDao.insert(batch);
            else if (batchDao.update(batch) == 0) throw new ApiException(404, "batch_missing", "选课批次不存在。");
            return batch;
        });
    }

    public void adminDeleteBatch(String id) {
        db.write(() -> {
            if (batchDao.deleteById(id) == 0) throw new ApiException(404, "batch_missing", "选课批次不存在。");
            return null;
        });
    }

    /** 管理员特殊调剂：手工为学生加课或退课（不受选课时间窗限制，仍校验容量与重复）。 */
    public Enrollment adminForceEnroll(String studentId, String courseId) {
        return db.write(() -> {
            Course course = enrollments.lockForEnrollment(studentId, courseId);
            long now = System.currentTimeMillis();
            User student = userDao.findById(studentId);
            if (student == null || !student.isStudent()) throw new ApiException(404, "student_missing", "学生账号不存在。");
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            List<Enrollment> selected = enrollmentDao.findByStudentId(studentId);
            if (!student.isActive()) throw new ApiException(409,"student_disabled","该学生账号已停用。");
            var decision = checkSelectable(course,selected,termDao.getCurrentTerm(),new WindowCheck(true,"",0,0,""),rules.passedGroups(studentId),0);
            if (!decision.allowed()) throw new ApiException(409,"selection_conflict",decision.message());
            if (enrollmentDao.countByCourseId(courseId) >= course.capacity()) {
                throw new ApiException(409, "course_full", "课程容量已满，请先调整容量后再手工补选。");
            }
            String eid = UUID.randomUUID().toString();
            enrollmentDao.insert(eid, studentId, courseId, now);
            enrollments.finishEnrollment(studentId, course);
            notificationDao.insert(new Notification(
                    UUID.randomUUID().toString(), studentId, "COURSE_NOTICE",
                    "教务调剂补选通知",
                    "教务管理员已为您手工补选课程“" + course.id() + " " + course.name() + "”。",
                    courseId, false, now
            ));
            return new Enrollment(eid, course, now);
        });
    }

    public void adminForceDrop(String enrollmentId) {
        db.write(() -> {
            String cid = enrollmentDao.findCourseIdByEnrollmentId(enrollmentId);
            if (cid == null) throw new ApiException(404, "enrollment_missing", "选课记录不存在。");
            enrollments.lockForCourseChange(cid);
            if (!cid.equals(enrollmentDao.findCourseIdByEnrollmentId(enrollmentId)))
                throw new ApiException(409, "stale_version", "选课记录已发生变化，请刷新后重新确认。");
            userDao.incrementRevisionsForCourse(cid);
            enrollmentDao.deleteAnyById(enrollmentId);
            enrollments.onSeatFreed(cid, termDao.getCurrentTerm(), System.currentTimeMillis());
            return null;
        });
    }

    /** 管理员批量导入账号与课程（CSV 解析后提交）。 */
    public Map<String, Object> adminImportUsers(List<Map<String, Object>> rows) {
        return db.write(() -> {
            Set<String> logins = new HashSet<>();
            for (var row : rows) {
                logins.add(String.valueOf(row.getOrDefault("id", "")).trim());
                logins.add(String.valueOf(row.getOrDefault("username", "")).trim());
            }
            userDao.reserveLogins(logins);
            int created = 0, skipped = 0;
            List<String> errors = new ArrayList<>();
            long now = System.currentTimeMillis();
            for (int i = 0; i < rows.size(); i++) {
                Map<String, Object> r = rows.get(i);
                String id = String.valueOf(r.getOrDefault("id", "")).trim();
                String username = String.valueOf(r.getOrDefault("username", "")).trim();
                String name = String.valueOf(r.getOrDefault("name", "")).trim();
                String role = String.valueOf(r.getOrDefault("role", "STUDENT")).trim().toUpperCase();
                String dept = String.valueOf(r.getOrDefault("department", "")).trim();
                String major = String.valueOf(r.getOrDefault("major", "")).trim();
                int grade;
                try { grade = importNumber(r, "grade", 2024); }
                catch (IllegalArgumentException invalid) { skipped++; errors.add("第 " + (i+1) + " 行：" + invalid.getMessage()); continue; }
                if (!(r.get("password") instanceof String pw) || !PasswordUtil.validNewPassword(pw)) {
                    skipped++; errors.add("第 " + (i + 1) + " 行" + PasswordUtil.passwordHint()); continue;
                }
                if (id.length() > 20 || username.length() > 80 || name.length() > 80 || dept.length() > 80 || major.length() > 80) {
                    skipped++; errors.add("第 " + (i + 1) + " 行账号字段过长"); continue;
                }
                if (id.isEmpty() || username.isEmpty() || name.isEmpty() || !Set.of("STUDENT", "TEACHER").contains(role)) {
                    skipped++; errors.add("第 " + (i + 1) + " 行缺少必填字段或角色无效"); continue;
                }
                if (userDao.loginExists(id) || (!id.equals(username) && userDao.loginExists(username))) {
                    skipped++; errors.add("第 " + (i + 1) + " 行编号或用户名已存在（" + id + "）"); continue;
                }
                userDao.insert(new User(id, username, name, role, "ACTIVE", dept, grade, major, now),
                        PasswordUtil.hashPassword(pw));
                created++;
            }
            return Map.of("created", created, "skipped", skipped, "errors", errors);
        });
    }

    public Map<String, Object> adminImportCourses(List<Map<String, Object>> rows) {
        return db.write(() -> {
            courseDao.reserveSchedule();
            int created = 0, skipped = 0;
            List<String> errors = new ArrayList<>();
            for (int i = 0; i < rows.size(); i++) {
                Map<String, Object> r = rows.get(i);
                try {
                    String id = String.valueOf(r.getOrDefault("id", "")).trim();
                    String name = String.valueOf(r.getOrDefault("name", "")).trim();
                    String group = String.valueOf(r.getOrDefault("courseGroup", "")).trim();
                    String teacherId = String.valueOf(r.getOrDefault("teacherId", "")).trim();
                    int credits = importNumber(r, "credits", 2);
                    int capacity = importNumber(r, "capacity", 40);
                    int minStu = importNumber(r, "minStudents", 5);
                    String category = String.valueOf(r.getOrDefault("category", "专业选修")).trim();
                    int day = importNumber(r, "day", 1);
                    int sp = importNumber(r, "startPeriod", 1);
                    int ep = importNumber(r, "endPeriod", 2);
                    String location = String.valueOf(r.getOrDefault("location", "")).trim();
                    String desc = String.valueOf(r.getOrDefault("description", "")).trim();
                    if (id.length() > 20 || name.length() > 100 || group.length() > 40 || category.length() > 80
                            || location.length() > 100 || desc.length() > 500) {
                        skipped++; errors.add("第 " + (i + 1) + " 行课程字段过长"); continue;
                    }
                    if (id.isEmpty() || name.isEmpty() || location.isEmpty() || courseDao.findById(id) != null) {
                        skipped++; errors.add("第 " + (i + 1) + " 行课程信息缺失或编号已存在"); continue;
                    }
                    User teacher = userDao.findById(teacherId);
                    if (teacher == null || !teacher.isTeacher()) {
                        skipped++; errors.add("第 " + (i + 1) + " 行教师编号无效：" + teacherId); continue;
                    }
                    validateCourseFields(credits,capacity,day,sp,ep);
                    if (minStu < 0 || minStu > capacity) throw new ApiException(400,"invalid_minimum","最低开班人数超出容量");
                    assertNoScheduleConflict(teacher.id(), teacher.name(), location, day, sp, ep, "");
                    courseDao.insert(new Course(id, CURRENT_TERM_ID, name, group, teacher.id(), teacher.name(), credits, capacity,
                            minStu, category, day, sp, ep, location, desc, "平时成绩 40% + 期末考核 60%", "", ""));
                    created++;
                } catch (IllegalArgumentException | ApiException ex) {
                    skipped++; errors.add("第 " + (i + 1) + " 行：" + ex.getMessage());
                }
            }
            return Map.of("created", created, "skipped", skipped, "errors", errors);
        });
    }

    private static int importNumber(Map<String,Object> row,String key,int fallback) {
        Object value = row.get(key);
        if (value == null || value.toString().isBlank()) return fallback;
        try { return new java.math.BigDecimal(value.toString().trim()).intValueExact(); }
        catch (ArithmeticException | NumberFormatException e) { throw new IllegalArgumentException(key + " 必须是整数"); }
    }

    public Term getTerm() {
        return db.read(termDao::getCurrentTerm);
    }

    public Term adminUpdateTerm(String name, int weeks, int creditLimit, long selectionStart, long selectionEnd) {
        if (weeks < 1 || weeks > 30) throw new ApiException(400, "invalid_weeks", "学期周数需在 1–30 之间。");
        if (creditLimit < 1 || creditLimit > 60) throw new ApiException(400, "invalid_credit_limit", "学分上限需在 1–60 之间。");
        if (selectionEnd <= selectionStart) throw new ApiException(400, "invalid_window", "选课结束时间必须晚于开始时间。");
        return db.write(() -> {
            Term term = new Term(CURRENT_TERM_ID, name, weeks, creditLimit, selectionStart, selectionEnd);
            termDao.updateTerm(term);
            // 先持有学期更新锁，再校验新上限；不满足时整笔事务回滚。
            if (creditLimit < enrollmentDao.highestCreditTotal(CURRENT_TERM_ID, null))
                throw new ApiException(409,"credit_limit","学分上限低于学生已选学分，请先核对课表。");
            return term;
        });
    }

    public void recordOperation(OperationLog log) {
        db.write(() -> {
            operationLogDao.insert(log);
            return null;
        });
    }

    public List<OperationLog> adminSearchLogs(String operator, String action, String method, String result, int limit) {
        return db.read(() -> operationLogDao.search(operator, action, method, result, limit));
    }

    private static void validateCourseFields(int credits, int capacity, int day, int startPeriod, int endPeriod) {
        if (credits < 1 || credits > 12) throw new ApiException(400, "invalid_credits", "学分需在 1–12 之间。");
        if (capacity < 1 || capacity > 500) throw new ApiException(400, "invalid_capacity", "课程容量需在 1–500 之间。");
        if (day < 1 || day > 7) throw new ApiException(400, "invalid_day", "上课星期需在 1–7 之间。");
        if (startPeriod < 1 || endPeriod > 12 || endPeriod < startPeriod) {
            throw new ApiException(400, "invalid_period", "上课节次范围不正确（1–12 节，且结束节次不小于开始节次）。");
        }
    }
}
