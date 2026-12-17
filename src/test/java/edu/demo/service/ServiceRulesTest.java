package edu.demo.service;

import edu.demo.dao.*;
import edu.demo.model.*;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.function.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ServiceRulesTest {
    private final Transactions tx = new Transactions() {
        public <T> T read(Supplier<T> task) { return task.get(); }
        public <T> T write(Supplier<T> task) { return task.get(); }
    };

    // 每个替身只实现该场景允许的 DAO 操作。意外查询立即报错。
    private static <T> T fake(Class<T> type, BiFunction<String,Object[],Object> call) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> call.apply(method.getName(), args)));
    }

    private static User student(String id, boolean active) {
        return new User(id,id,id,"STUDENT",active ? "ACTIVE" : "DISABLED","",2024,"软件工程",0);
    }

    private static void rejected(int status, String code, Runnable action) {
        ApiException error = assertThrows(ApiException.class, action::run);
        assertEquals(status, error.status);
        assertEquals(code, error.code);
    }

    @Test void oneCredentialLookupPerLoginAndRevocationSurvivesFailures() {
        String hash = PasswordUtil.hashPassword("valid-password");
        List<String> calls = new ArrayList<>();
        var accounts = fake(UserDao.class, (method, args) -> {
            assertEquals("findCredential", method);
            calls.add(method);
            String id = (String) args[0];
            if ("offline".equals(id)) throw new DataAccessException("offline");
            return "unknown".equals(id) ? null : new UserCredential(student(id, !"disabled".equals(id)),hash);
        });
        var sessions = fake(SessionDao.class, (method, args) -> {
            calls.add(method);
            if ("insertSession".equals(method)) assertEquals(64, ((String) args[0]).length());
            return null;
        });
        var auth = new AuthService(tx, accounts, sessions);
        var issued = auth.create("ok","valid-password",true,false,null,null);
        assertEquals("ok", issued.identity().user().id());
        assertEquals(PasswordUtil.digest(issued.sessionToken()), issued.identity().tokenHash());
        assertEquals(PasswordUtil.digest(issued.rememberToken()), issued.identity().rememberHash());
        for (String account : List.of("unknown","disabled","ok","offline")) {
            calls.clear();
            Runnable login = () -> auth.create(account, "ok".equals(account) ? "wrong" : "valid-password",
                    false,false,issued.sessionToken(),issued.rememberToken());
            switch (account) {
                case "disabled" -> rejected(403,"account_disabled",login);
                case "offline" -> assertThrows(DataAccessException.class,login::run);
                default -> rejected(401,"invalid_credentials",login);
            }
            assertEquals(1, Collections.frequency(calls,"findCredential"));
            assertTrue(calls.contains("deleteSession") && calls.contains("deleteRememberTokens"));
            assertTrue(calls.indexOf("deleteSession") < calls.indexOf("findCredential"));
            assertFalse(calls.contains("insertSession"));
        }
    }

    private static Course course(String id, String group, int day, int credits) {
        return new Course(id,1,id,group,"T","老师",credits,1,1,"专业",day,1,2,"","","","","");
    }

    private final Course target = course("C","G",1,3);
    private final List<Enrollment> selected = new ArrayList<>();
    private final List<CompletedCourse> history = new ArrayList<>();
    private final List<WaitlistEntry> queue = new ArrayList<>();
    private final List<Notification> notices = new ArrayList<>();
    private final List<String> locks = new ArrayList<>();
    private final List<String> inserted = new ArrayList<>();
    private boolean open = true;
    private long count;

    private EnrollmentService service() {
        UserDao users = fake(UserDao.class, (method,args) -> switch (method) {
            case "findById" -> student((String) args[0], !"disabled".equals(args[0]));
            case "getRevision" -> {
                if ((boolean) args[1]) locks.add("user:" + args[0]);
                yield 4L;
            }
            case "incrementRevision" -> 1;
            default -> throw new AssertionError(method);
        });
        TermDao terms = fake(TermDao.class, (method,args) -> switch (method) {
            case "getCurrentTerm" -> new Term(1,"2026 秋季",16,6,0,open ? Long.MAX_VALUE : 1);
            case "shareRules" -> null;
            default -> throw new AssertionError(method);
        });
        CourseDao courses = fake(CourseDao.class, (method,args) -> {
            if (method.equals("findByIdForUpdate")) locks.add("course:" + args[0]);
            else assertEquals("findById", method);
            return target;
        });
        EnrollmentDao enrollments = fake(EnrollmentDao.class, (method,args) -> switch (method) {
            case "findByStudentId" -> "S".equals(args[0]) ? new ArrayList<>(selected) : List.of();
            case "countByCourseId" -> count;
            case "deleteById" -> { count--; yield 1; }
            case "insert" -> { inserted.add((String) args[1]); count++; yield null; }
            default -> throw new AssertionError(method);
        });
        FavoriteDao favorites = fake(FavoriteDao.class, (method,args) -> switch (method) {
            case "findWatchersByCourseId" -> List.of("watcher");
            case "findDrafts" -> List.of();
            default -> throw new AssertionError(method);
        });
        WaitlistDao waiting = fake(WaitlistDao.class, (method,args) -> switch (method) {
            case "findByCourseId" -> List.copyOf(queue);
            case "findByStudentId" -> queue.stream().filter(e -> e.studentId().equals(args[0])).toList();
            case "deleteById" -> queue.removeIf(e -> e.id().equals(args[0])) ? 1 : 0;
            default -> throw new AssertionError(method);
        });
        NotificationDao notifications = fake(NotificationDao.class, (method,args) -> {
            notices.add((Notification) args[0]);
            return null;
        });
        StudyPlanDao plans = fake(StudyPlanDao.class, (method,args) -> {
            assertEquals("findCompletedByStudentId", method);
            return history;
        });
        var rules = new SelectionRules(fake(BatchDao.class, (method,args) -> List.of()), plans);
        return new EnrollmentService(tx,users,terms,courses,enrollments,favorites,waiting,notifications,rules);
    }

    @Test void sixGuardsAndSuccessfulEnrollment() {
        var enrollment = service();
        Runnable save = () -> enrollment.saveEnrollment("S",null,"C",null);
        open = false;
        rejected(409,"selection_closed",save);
        open = true;
        history.add(new CompletedCourse("S","G","G",3,60,""));
        rejected(409,"selection_conflict",save);
        history.clear();
        for (Course other : List.of(target,course("A","G",2,2),course("B","H",1,2),course("D","I",3,4))) {
            selected.add(new Enrollment("E",other,0));
            rejected(409,"selection_conflict",save);
            selected.clear();
        }
        count = 1;
        rejected(409,"course_full",save);
        assertTrue(inserted.isEmpty());
        count = 0;
        save.run();
        assertEquals(List.of("S"), inserted);
    }

    @Test void versionChecksBeforeChangingRoster() {
        var enrollment = service();
        selected.add(new Enrollment("E",target,0));
        rejected(428,"version_required",() -> enrollment.deleteEnrollment("S",null,null));
        rejected(412,"stale_version",() -> enrollment.deleteEnrollment("S","E","\"3\""));
        rejected(412,"stale_version",() -> enrollment.saveEnrollment("S","E","C","\"3\""));
        assertEquals(0,count);
    }

    @Test void sortedLocksAreIndependentOfQueuePriority() {
        selected.add(new Enrollment("E",target,0));
        count = 1;
        for (String id : List.of("disabled","Z","A")) {
            queue.add(new WaitlistEntry(id,id,"C",target,queue.size()+1,queue.size()));
        }
        service().deleteEnrollment("S","E","\"4\"");
        assertEquals(List.of("Z"), inserted);
        assertEquals("WAITLIST_PROMOTED", notices.get(0).type());
        assertEquals("Z", notices.get(0).userId());
        assertEquals(List.of("A"), queue.stream().map(WaitlistEntry::studentId).toList());
        assertEquals(List.of("course:C","user:A","user:S","user:Z","user:disabled","user:watcher"),locks);
    }

    @Test void vacantSeatAlertsWatcher() {
        selected.add(new Enrollment("E",target,0));
        count = 1;
        service().deleteEnrollment("S","E","\"4\"");
        assertTrue(inserted.isEmpty());
        assertEquals(1, notices.size());
        assertEquals("SEAT_OPEN", notices.get(0).type());
        assertEquals("watcher", notices.get(0).userId());
    }
}
