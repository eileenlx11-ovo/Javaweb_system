package edu.demo;

import edu.demo.util.Database;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;
import java.util.zip.ZipFile;

/** 对旧库的独立副本执行真实升级和重开，核对每条选课、成绩、候补和审批记录。 */
public final class AcademicUpgradeCheck {
    private record Snapshot(int rows,String sha256) {}
    private static Snapshot digest(Connection c,String table) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        int rows = 0;
        String fields = table.equals("favorites") ? "student_id,course_id,watch_seat,created_at" : "*";
        try (Statement s=c.createStatement(); ResultSet r=s.executeQuery("SELECT "+fields+" FROM "+table+" ORDER BY 1,2")) {
            int n=r.getMetaData().getColumnCount();
            while(r.next()) {
                rows++;
                for(int i=1;i<=n;i++) {
                    String field=r.getString(i);
                    byte[] data=field == null ? new byte[0] : field.getBytes(StandardCharsets.UTF_8);
                    digest.update(java.nio.ByteBuffer.allocate(4).putInt(field==null?-1:data.length).array());
                    digest.update(data);
                }
            }
        }
        return new Snapshot(rows,HexFormat.of().formatHex(digest.digest()));
    }
    private record Choice(String student,String id) {}
    private record Subject(String student,int term,String group, String individual) {}
    private static Subject subject(ResultSet row) throws SQLException {
        String group=row.getString(4);
        return new Subject(row.getString(1),row.getInt(3),group,group.isBlank()?row.getString(2):"");
    }

    // 独立按学生、学期和课程组逐条计算期望值，避免照抄升级脚本。
    private static Set<Choice> plans(Connection c,boolean projectUpgrade) throws SQLException {
        Set<Subject> occupied=new HashSet<>();
        Set<Choice> result=new HashSet<>();
        if (projectUpgrade) {
            try (Statement s=c.createStatement(); ResultSet r=s.executeQuery("""
                    SELECT e.student_id,e.course_id,t.term_id,t.course_group FROM enrollments e
                    JOIN courses t ON t.id=e.course_id""")) {
                while (r.next()) occupied.add(subject(r));
            }
        }
        try (Statement s=c.createStatement(); ResultSet r=s.executeQuery("""
                SELECT f.student_id,f.course_id,t.term_id,t.course_group FROM favorites f
                JOIN courses t ON t.id=f.course_id WHERE f.in_plan
                ORDER BY f.student_id,f.created_at DESC,f.course_id""")) {
            while (r.next()) if (!projectUpgrade || occupied.add(subject(r))) {
                result.add(new Choice(r.getString(1),r.getString(2)));
            }
        }
        return result;
    }

    static void testV4(Path root) throws Exception {
        Path path=Files.createTempDirectory(root,"draft-v4-").resolve("registration");
        Database demo=new Database(path);
        try {
            demo.write(c -> {
                Database.exec(c,"UPDATE schema_version SET version=4 WHERE version=5");
                // 时间不同、时间相同、已经正式选课三种情况，再加入同一时间的不同课程。
                Database.exec(c,"""
                        INSERT INTO favorites(student_id,course_id,in_plan,watch_seat,created_at) VALUES
                        ('S001','C009',TRUE,TRUE,1867312400000),
                        ('S001','C010',TRUE,TRUE,1767312410000),
                        ('S002','C009',TRUE,TRUE,1867312410000),
                        ('S007','C017',TRUE,FALSE,1867312410000),
                        ('S007','C001',TRUE,FALSE,1867312410000)
                        """);
                return null;
            });
        } finally { demo.close(); }
        verify(path);
        try (Connection c=DriverManager.getConnection(url(path),"sa","")) {
            Set<Choice> actual=plans(c,false);
            if (!actual.equals(Set.of(new Choice("S001","C009"),new Choice("S001","C002"),
                    new Choice("S007","C017"),new Choice("S007","C001"))))
                throw new AssertionError("同科不同班或不同科同节次处理有误 "+actual);
        }
    }

    private static String url(Path file) {
        return "jdbc:h2:file:"+file.toAbsolutePath().toString().replace('\\','/')+";IFEXISTS=TRUE";
    }

    public static void main(String[] args) throws Exception {
        if (args.length!=1) throw new IllegalArgumentException("请指定离线数据库副本路径（不含 .mv.db）");
        verify(Path.of(args[0]).toAbsolutePath());
    }

    private static void verify(Path file) throws Exception {
        String url=url(file);
        Map<String,Snapshot> before=new LinkedHashMap<>();
        int count;
        long version;
        Set<Choice> expected;
        try(Connection c=DriverManager.getConnection(url,"sa","")) {
            version=Database.scalar(c,"SELECT MAX(version) FROM schema_version");
            if (version!=3 && version!=4) throw new IllegalArgumentException("需要 v3 或 v4 的离线副本");
            List<String> tables=new ArrayList<>(List.of("enrollments","favorites","waitlists","completed_courses",
                    "capacity_requests","course_announcements","notifications","remember_tokens","auth_sessions"));
            if(version==4) tables.addAll(List.of("terms","users","courses","study_plans","study_module_rules",
                    "selection_batches","operation_logs"));
            for(String t:tables) before.put(t,digest(c,t));
            count=plans(c,false).size();
            expected=plans(c,true);
        }
        for (int pass=1;pass<=2;pass++) {
            Database db=new Database(file);
            db.close();
            try(Connection c=DriverManager.getConnection(url,"sa","")) {
                if(Database.scalar(c,"SELECT MAX(version) FROM schema_version")!=Database.CURRENT_SCHEMA_VERSION)
                    throw new AssertionError("schema version");
                for (var e:before.entrySet()) if(!e.getValue().equals(digest(c,e.getKey())))
                    throw new AssertionError(e.getKey()+" 数据发生变化");
                if(!expected.equals(plans(c,false))) throw new AssertionError("预选清单与逐项核对结果不一致");
            }
        }
        try(ZipFile backup=new ZipFile(file+(version==4?".before-v5.zip":".before-v4.zip"))) {
            if(backup.stream().noneMatch(e->e.getName().endsWith(".mv.db"))) throw new AssertionError("备份缺失");
        }
        before.forEach((table,s)->System.out.println(table+" rows="+s.rows()+
            (table.equals("favorites")?" preserved incl. watch flags and timestamps":" unchanged")));
        System.out.println("drafts before="+count+" after="+expected.size()+" duplicates kept as favorites="+(count-expected.size()));
        System.out.println("PASS v"+version+" to v"+Database.CURRENT_SCHEMA_VERSION+" upgrade and reopen: enrollment SHA-256 "+before.get("enrollments").sha256());
    }
}
