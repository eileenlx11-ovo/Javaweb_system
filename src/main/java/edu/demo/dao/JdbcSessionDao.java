package edu.demo.dao;

import edu.demo.model.Identity;
import edu.demo.model.User;

/** SessionDao 的 JDBC 实现类。 */
public final class JdbcSessionDao extends JdbcDao implements SessionDao {
    public JdbcSessionDao(TransactionManager tx) { super(tx); }

    @Override
    public Identity findActiveSession(String tokenHash, long now) {
        return one(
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
    public User findRememberedUserForUpdate(String rememberTokenHash, long now) {
        return one(
                "SELECT u.id, u.username, u.name, u.role, u.status, u.department, u.grade, u.major, u.created_at "
                        + "FROM remember_tokens t JOIN users u ON t.user_id = u.id "
                        + "WHERE t.token_hash = ? AND t.expires_at > ? FOR UPDATE",
                JdbcUserDao::mapUser,
                rememberTokenHash, now);
    }

    @Override
    public String findRememberHashBySession(String sessionTokenHash) {
        return one("SELECT remember_hash FROM auth_sessions WHERE token_hash = ?",
                r -> r.getString(1), sessionTokenHash);
    }

    @Override
    public void insertSession(String tokenHash, String userId, String csrfToken,
                              long expiresAt, String rememberHash) {
        exec(
                "INSERT INTO auth_sessions(token_hash, user_id, csrf_token, expires_at, remember_hash) VALUES(?,?,?,?,?)",
                tokenHash, userId, csrfToken, expiresAt, rememberHash);
    }

    @Override
    public void insertRememberToken(String tokenHash, String userId, long expiresAt) {
        exec("INSERT INTO remember_tokens(token_hash, user_id, expires_at) VALUES(?,?,?)",
                tokenHash, userId, expiresAt);
    }

    @Override
    public void deleteSession(String tokenHash) {
        exec("DELETE FROM auth_sessions WHERE token_hash = ?", tokenHash);
    }

    @Override
    public void deleteSessionOrExpired(String tokenHash, long now) {
        exec("DELETE FROM auth_sessions WHERE token_hash = ? OR expires_at <= ?", tokenHash, now);
    }

    @Override
    public void deleteRememberTokens(String hashA, String hashB) {
        exec("DELETE FROM remember_tokens WHERE token_hash = ? OR token_hash = ?", hashA, hashB);
    }

    @Override
    public void deleteExpiredRememberTokens(long now) {
        exec("DELETE FROM remember_tokens WHERE expires_at <= ?", now);
    }

    @Override
    public void deleteAllByUserId(String userId) {
        exec("DELETE FROM auth_sessions WHERE user_id = ?", userId);
        exec("DELETE FROM remember_tokens WHERE user_id = ?", userId);
    }
}
