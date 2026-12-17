package edu.demo.dao;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.function.Supplier;

public final class TransactionManager implements Transactions {
    @FunctionalInterface
    interface ConnectionSource {
        Connection open() throws SQLException;
    }

    private final ConnectionSource source;
    private final ThreadLocal<Connection> current = new ThreadLocal<>();

    public TransactionManager(DbConfig config) {
        this(() -> open(config));
    }

    TransactionManager(ConnectionSource source) {
        this.source = source;
    }

    Connection currentConnection() {
        Connection connection = current.get();
        if (connection == null) throw new IllegalStateException("DAO 调用必须位于事务内");
        return connection;
    }

    @Override public <T> T read(Supplier<T> action) { return run(action, true); }
    @Override public <T> T write(Supplier<T> action) { return run(action, false); }

    private static Connection open(DbConfig config) throws SQLException {
        config.validate();
        // Tomcat 的公共类加载器不负责发现 WAR 内的 JDBC 驱动。
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            throw new DataAccessException("缺少 MySQL Connector/J", e);
        }
        return DriverManager.getConnection(config.url(), config.user(), config.password());
    }

    /** 卸载 WAR 时只回收本应用类加载器注册的驱动，保留容器共享驱动。 */
    public static void releaseDrivers() {
        var owner = TransactionManager.class.getClassLoader();
        for (var driver : DriverManager.drivers().toList()) {
            if (driver.getClass().getClassLoader() != owner) continue;
            try {
                com.mysql.cj.jdbc.AbandonedConnectionCleanupThread.checkedShutdown();
                DriverManager.deregisterDriver(driver);
            } catch (SQLException e) {
                throw new DataAccessException("卸载 JDBC 驱动失败", e);
            }
        }
    }

    private <T> T run(Supplier<T> action, boolean readOnly) {
        if (current.get() != null) throw new IllegalStateException("事务内请直接调用领域操作，避免二次提交");
        try (Connection c = source.open()) {
            c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            c.setReadOnly(readOnly);
            c.setAutoCommit(false);
            current.set(c);
            try {
                T result = action.get();
                c.commit();
                return result;
            } catch (SQLException | RuntimeException | Error failure) {
                try { c.rollback(); } catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            } finally {
                current.remove();
            }
        } catch (SQLException e) {
            throw new DataAccessException("数据库连接或事务失败", e);
        }
    }
}
