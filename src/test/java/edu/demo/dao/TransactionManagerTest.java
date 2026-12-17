package edu.demo.dao;

import java.lang.reflect.Proxy;
import java.sql.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TransactionManagerTest {
    @Test void missingConfigurationDoesNotFabricateAResult() {
        var tx = new TransactionManager(new DbConfig(null, null, null));
        var courses = new JdbcCourseDao(tx);
        assertThrows(DataAccessException.class, () -> tx.read(() -> courses.search("", "")));
        assertThrows(IllegalStateException.class, tx::currentConnection);
    }

    @Test void rollbackAndResourceCleanupAlsoApplyToQueryErrors() throws SQLException {
        List<String> events = new ArrayList<>();
        Connection connection = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    events.add(method.getName());
                    switch (method.getName()) {
                        case "setTransactionIsolation" -> assertEquals(Connection.TRANSACTION_READ_COMMITTED, args[0]);
                        case "setAutoCommit" -> assertEquals(false, args[0]);
                        case "prepareStatement" -> throw new SQLException("unavailable table");
                        case "setReadOnly", "commit", "rollback", "close" -> { }
                        default -> throw new AssertionError(method);
                    }
                    return null;
                });
        // 不依赖驱动注册顺序，也不访问网络。
        var tx = new TransactionManager(() -> connection);
        var courses = new JdbcCourseDao(tx);
        var failure = assertThrows(DataAccessException.class, () -> tx.read(() -> courses.search("","")));
        assertInstanceOf(SQLException.class, failure.getCause());
        assertEquals(List.of("setTransactionIsolation","setReadOnly","setAutoCommit",
                "prepareStatement","rollback","close"),events);
        assertThrows(IllegalStateException.class, tx::currentConnection);
        events.clear();
        assertThrows(IllegalArgumentException.class, () -> tx.write(() -> {
            throw new IllegalArgumentException("rejected");
        }));
        assertEquals(List.of("rollback","close"), events.subList(3,5));
        events.clear();
        assertEquals("saved", tx.write(() -> "saved"));
        assertEquals(List.of("commit","close"),events.subList(3,5));
        assertThrows(IllegalStateException.class, tx::currentConnection);
    }
}
