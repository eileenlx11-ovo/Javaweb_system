package edu.demo;

import java.nio.file.*;
import java.util.Map;
import edu.demo.dao.jdbc.*;
import edu.demo.service.AuthService;
import edu.demo.service.CourseService;
import edu.demo.util.ApiException;
import edu.demo.util.Database;
import edu.demo.util.PasswordUtil;
import static edu.demo.util.Database.*;

/** 使用临时磁盘数据库验证持久化；不读写项目的正式 data 目录。 */
public final class DatabaseCheck {
    static void require(boolean condition,String message) { if(!condition) throw new AssertionError(message); }
    static CourseService courseService(Database db) {
        return new CourseService(db, new JdbcUserDao(), new JdbcSessionDao(), new JdbcTermDao(),
                new JdbcBatchDao(), new JdbcCourseDao(), new JdbcStudyPlanDao(), new JdbcEnrollmentDao(), new JdbcFavoriteDao(), new JdbcWaitlistDao(), new JdbcNotificationDao(), new JdbcTeacherActionDao(), new JdbcOperationLogDao());
    }
    static AuthService authService(Database db) { return new AuthService(db, new JdbcUserDao(), new JdbcSessionDao()); }
    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory(Path.of(args[0]),"database-check-");
        AcademicUpgradeCheck.testV4(root);
        Path file=root.resolve("registration");
        Database db=new Database(file);
        CourseService courses=courseService(db);
        AuthService auth=authService(db);
        var issued=auth.create("student01","123456",true,false,null,null);
        db.write(c -> {
            long now=System.currentTimeMillis();
            exec(c,"UPDATE terms SET selection_start=?,selection_end=?",now-86400000,now+86400000);
            exec(c,"UPDATE selection_batches SET start_time=?,end_time=? WHERE target_grade=2024",now-86400000,now+86400000);
            return null;
        });
        var first=courses.saveEnrollment("S001",null,"C001",null);
        db.write(c -> {
            exec(c,"UPDATE courses SET name=?,credits=? WHERE id=?","数据库中的新课名",5,"C001");
            return null;
        });
        require(courses.courseDetail("C001",issued.identity().user()).get("name").equals("数据库中的新课名"),"catalog must query SQL, not cached seed");
        require(courses.courseDetail("C001",issued.identity().user()).get("credits").equals(5),"credits must query SQL");
        System.out.println("PASS SQL changes are reflected immediately in catalog and credits");
        db.read(c -> {
            require(scalar(c,"SELECT COUNT(*) FROM enrollments WHERE student_id='S001'")==1,"row stored");
            require(scalar(c,"SELECT COUNT(*) FROM auth_sessions WHERE token_hash=?",issued.sessionToken())==0,"session token must not be stored raw");
            require(scalar(c,"SELECT COUNT(*) FROM remember_tokens WHERE token_hash=?",issued.rememberToken())==0,"remember token must not be stored raw");
            require(scalar(c,"SELECT COUNT(*) FROM users WHERE password_hash='123456'")==0,"password must be hashed");
            return null;
        });
        db.close();
        db=new Database(file); courses=courseService(db); auth=authService(db);
        require(db.read(c -> one(c,"SELECT name FROM courses k JOIN enrollments e ON e.course_id=k.id WHERE e.id=?",r->r.getString(1), first.id())).equals("数据库中的新课名"),"restart must not overwrite seed or enrollment");
        require(auth.current(issued.sessionToken())!=null,"session is persisted");
        var recovered=auth.create("","",false,true,null,issued.rememberToken());
        require(recovered.identity().user().id().equals("S001"),"remember recovery after reopen");
        System.out.println("PASS reopen retains modified courses, enrollments, sessions and remember credentials");
        final String hash=PasswordUtil.digest(recovered.sessionToken());
        db.write(c -> { exec(c,"UPDATE auth_sessions SET expires_at=0 WHERE token_hash=?",hash); return null; });
        require(auth.current(recovered.sessionToken())==null,"expired session rejected on server");
        db.write(c -> { exec(c,"UPDATE remember_tokens SET expires_at=0"); return null; });
        try { auth.create("","",false,true,null,issued.rememberToken()); throw new AssertionError("expired remember credential accepted"); }
        catch(ApiException e) { require(e.status==401,"expiry must return 401"); }
        System.out.println("PASS server rejects expired database sessions and remember credentials");
        var second=courses.saveEnrollment("S001",null,"C002",null);
        Map<String,Object> snapshot=courses.listEnrollments("S001");
        String etag=CourseService.etag(((Number)snapshot.get("revision")).longValue());
        try { courses.saveEnrollment("S001",second.id(),"C006",etag); throw new AssertionError("conflict accepted"); }
        catch(ApiException e) { require(e.status==409,"conflict status"); }
        require(db.read(c -> one(c,"SELECT course_id FROM enrollments WHERE id=?",r->r.getString(1), second.id())).equals("C002"),"failed transaction changed original course");
        require(courses.listEnrollments("S001").get("revision").equals(snapshot.get("revision")),"failed transaction changed revision");
        System.out.println("PASS failed replacement leaves original enrollment and revision intact");
        final CourseService snapshotCourses=courses;
        long before=((Number)courses.listEnrollments("S001").get("revision")).longValue();
        db.read(c -> {
            String original=one(c,"SELECT course_id FROM enrollments WHERE id=?",r -> r.getString(1),first.id());
            // 在两个 SELECT 之间用另一条连接提交，确定性重现跨表混合版本。
            snapshotCourses.saveEnrollment("S001",first.id(),"C006",CourseService.etag(before));
            long version=scalar(c,"SELECT revision FROM users WHERE id='S001'");
            require(original.equals("C001") && version==before,
                    "read snapshot mixed old course with new revision: expected="+before+", actual="+version);
            return null;
        });
        require(((Number)snapshotCourses.listEnrollments("S001").get("revision")).longValue()==before+1,"writer did not commit");
        System.out.println("PASS read snapshot retains matching course and revision across another committed connection");
        checkStudyProgress(db, courses);
        db.close();
        MigrationCheck.run(root);
    }

    private static void checkStudyProgress(Database db, CourseService courses) throws Exception {
        // 此演示学期覆盖四个年级。课程组下可有多个教学班，学分及修读要求只计一次。
        db.read(c -> {
            long missing = scalar(c, """
                    SELECT COUNT(*) FROM study_plans p
                    WHERE p.recommended_term = CONCAT('第', (2026 - p.grade) * 2 + 1, '学期')
                    AND NOT EXISTS (SELECT 1 FROM courses k WHERE k.term_id=1 AND k.course_group=p.course_group)
                    """);
            require(missing == 0, "示例排课缺少本学期建议课程，请补充对应教学班，有 " + missing + " 条培养要求未匹配");
            require(scalar(c, """
                    SELECT COUNT(*) FROM courses a JOIN courses b ON a.id<b.id AND a.term_id=b.term_id
                    AND a.day_of_week=b.day_of_week AND a.start_period<=b.end_period AND a.end_period>=b.start_period
                    WHERE a.teacher_id=b.teacher_id OR a.location=b.location
                    """) == 0, "示例教学班存在教师或教室冲突");
            return null;
        });
        System.out.println("PASS demo curriculum: all current semester subjects offered, no teacher or room overlaps");
        var original = courses.studentStudyPlan("S001");
        db.write(c -> {
            exec(c, """
                    INSERT INTO completed_courses(student_id, course_group, course_name, credits, score) VALUES
                    ('S001','GEN-ENG1','大学英语（一）',3,59),
                    ('S001','OUTSIDE','方案外课程',5,100),
                    ('S001','GEN-LIT','信息检索与文献阅读',2,60),
                    ('S001','GEN-ART','科学史与技术社会',2,78),
                    ('S001','GEN-MUS','古典音乐鉴赏',2,91)
                    """);
            return null;
        });
        var updated = courses.studentStudyPlan("S001");
        require((int)updated.get("completedCredits") == (int)original.get("completedCredits") + 4,
                "通识选修按 4 学分上限计入，未通过和方案外课程不得抵扣");
        require(updated.get("requiredGapCredits").equals(original.get("requiredGapCredits")),
                "选修学分不能填补必修缺口");
        System.out.println("PASS credits: 59 excluded, 60 passed, electives capped, external credits kept separate");
    }
}
