package edu.demo.dao;

/** 只读取进程配置，不连接数据库。测试可以改用小写点号系统属性。 */
public record DbConfig(String url, String user, String password) {
    public static DbConfig load() {
        return new DbConfig(setting("COURSE_DB_URL"), setting("COURSE_DB_USER"), setting("COURSE_DB_PASSWORD"));
    }

    private static String setting(String name) {
        String value = System.getenv(name);
        return value != null ? value : System.getProperty(name.toLowerCase(java.util.Locale.ROOT).replace('_', '.'));
    }

    void validate() {
        if (url == null || !url.startsWith("jdbc:mysql://") || user == null || user.isBlank() || password == null)
            throw new DataAccessException("请配置 COURSE_DB_URL、COURSE_DB_USER 和 COURSE_DB_PASSWORD");
    }

    @Override public String toString() { return "DbConfig[redacted]"; }
}
