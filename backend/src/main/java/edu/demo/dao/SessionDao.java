package edu.demo.dao;

import edu.demo.model.Models.Identity;
import edu.demo.model.Models.User;
import java.sql.Connection;
import java.sql.SQLException;

/** 会话与保持登录令牌数据访问接口。 */
public interface SessionDao {
    Identity findActiveSession(Connection c, String tokenHash, long now) throws SQLException;

    User findRememberedUserForUpdate(Connection c, String rememberTokenHash, long now) throws SQLException;

    String findRememberHashBySession(Connection c, String sessionTokenHash) throws SQLException;

    void insertSession(Connection c, String tokenHash, String userId, String csrfToken, long expiresAt, String rememberHash) throws SQLException;

    void insertRememberToken(Connection c, String tokenHash, String userId, long expiresAt) throws SQLException;

    void deleteSession(Connection c, String tokenHash) throws SQLException;

    void deleteSessionOrExpired(Connection c, String tokenHash, long now) throws SQLException;

    void deleteRememberTokens(Connection c, String hashA, String hashB) throws SQLException;

    void deleteExpiredRememberTokens(Connection c, long now) throws SQLException;

    void deleteAllByUserId(Connection c, String userId) throws SQLException;
}
