package edu.demo.dao.jdbc;

import static edu.demo.util.Database.*;

import edu.demo.dao.SessionDao;
import edu.demo.model.Models.Identity;
import edu.demo.model.Models.User;
import java.sql.Connection;
import java.sql.SQLException;

/** SessionDao 的 JDBC 实现类。 */
public final class JdbcSessionDao implements SessionDao {

    @Override
    public Identity findActiveSession(Connection c, String tokenHash, long now) throws SQLException {
        return one(c,
                "SELECT u.id, u.username, u.name, u.role, u.status, u.department, u.grade, u.major, u.created_at, "
                        + "a.csrf_token, a.expires_at, a.token_hash, a.remember_hash "
                        + "FROM auth_sessions a JOIN users u ON a.user_id = u.id "
                        + "WHERE a.token_hash = ? AND a.expires_at > ?",
                r -> new Identity(
                        JdbcUserDao.mapUser(r),
                        r.getString("csrf_token"),
                        r.getLong("expires_at"),
                        r.getString("token_hash"),
                        r.getString("remember_hash")
                ),
                tokenHash, now);
    }

    @Override
    public User findRememberedUserForUpdate(Connection c, String rememberTokenHash, long now) throws SQLException {
        return one(c,
                "SELECT u.id, u.username, u.name, u.role, u.status, u.department, u.grade, u.major, u.created_at "
                        + "FROM remember_tokens t JOIN users u ON t.user_id = u.id "
                        + "WHERE t.token_hash = ? AND t.expires_at > ? FOR UPDATE",
                JdbcUserDao::mapUser,
                rememberTokenHash, now);
    }

    @Override
    public String findRememberHashBySession(Connection c, String sessionTokenHash) throws SQLException {
        return one(c, "SELECT remember_hash FROM auth_sessions WHERE token_hash = ?",
                r -> r.getString(1), sessionTokenHash);
    }

    @Override
    public void insertSession(Connection c, String tokenHash, String userId, String csrfToken,
                              long expiresAt, String rememberHash) throws SQLException {
        exec(c,
                "INSERT INTO auth_sessions(token_hash, user_id, csrf_token, expires_at, remember_hash) VALUES(?,?,?,?,?)",
                tokenHash, userId, csrfToken, expiresAt, rememberHash);
    }

    @Override
    public void insertRememberToken(Connection c, String tokenHash, String userId, long expiresAt) throws SQLException {
        exec(c, "INSERT INTO remember_tokens(token_hash, user_id, expires_at) VALUES(?,?,?)",
                tokenHash, userId, expiresAt);
    }

    @Override
    public void deleteSession(Connection c, String tokenHash) throws SQLException {
        exec(c, "DELETE FROM auth_sessions WHERE token_hash = ?", tokenHash);
    }

    @Override
    public void deleteSessionOrExpired(Connection c, String tokenHash, long now) throws SQLException {
        exec(c, "DELETE FROM auth_sessions WHERE token_hash = ? OR expires_at <= ?", tokenHash, now);
    }

    @Override
    public void deleteRememberTokens(Connection c, String hashA, String hashB) throws SQLException {
        exec(c, "DELETE FROM remember_tokens WHERE token_hash = ? OR token_hash = ?", hashA, hashB);
    }

    @Override
    public void deleteExpiredRememberTokens(Connection c, long now) throws SQLException {
        exec(c, "DELETE FROM remember_tokens WHERE expires_at <= ?", now);
    }

    @Override
    public void deleteAllByUserId(Connection c, String userId) throws SQLException {
        exec(c, "DELETE FROM auth_sessions WHERE user_id = ?", userId);
        exec(c, "DELETE FROM remember_tokens WHERE user_id = ?", userId);
    }
}
