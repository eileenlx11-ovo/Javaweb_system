package edu.demo.service;

import edu.demo.dao.SessionDao;
import edu.demo.dao.UserDao;
import edu.demo.model.Models.Identity;
import edu.demo.model.Models.User;
import edu.demo.util.ApiException;
import edu.demo.util.Database;
import edu.demo.util.PasswordUtil;
import java.sql.Connection;
import java.sql.SQLException;

/** 认证、会话与密码管理服务（仅依赖 DAO 接口）。 */
public final class AuthService {
    public static final int SESSION_SECONDS = 30 * 60;
    public static final int REMEMBER_SECONDS = 7 * 24 * 60 * 60;

    private final Database db;
    private final UserDao userDao;
    private final SessionDao sessionDao;

    public record Issued(Identity identity, String sessionToken, String rememberToken) { }

    public AuthService(Database db, UserDao userDao, SessionDao sessionDao) {
        this.db = db;
        this.userDao = userDao;
        this.sessionDao = sessionDao;
    }

    public Identity current(String token) throws SQLException {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) return null;
        return db.read(c -> sessionDao.findActiveSession(c, PasswordUtil.digest(token), System.currentTimeMillis()));
    }

    public Issued create(String username, String password, boolean remember, boolean fromCookie,
                         String oldSession, String oldRemember) throws SQLException {
        return db.write(c -> {
            long now = System.currentTimeMillis();
            User user;
            String rememberToken = null;
            String rememberHash = null;
            if (fromCookie) {
                user = sessionDao.findRememberedUserForUpdate(c, PasswordUtil.digest(oldRemember), now);
                if (user == null) {
                    throw new ApiException(401, "credentials_expired", "保持登录已失效，请重新登录。");
                }
                if (!user.isActive()) {
                    throw new ApiException(403, "account_disabled", "该账号已被管理员禁用，无法登录。");
                }
                rememberToken = oldRemember;
                rememberHash = PasswordUtil.digest(oldRemember);
            } else {
                user = userDao.findByLogin(c, username);
                String encoded = user == null ? null : userDao.findPasswordHashById(c, user.id());
                if (encoded == null || !PasswordUtil.verifyPassword(password, encoded)) {
                    throw new ApiException(401, "invalid_credentials", "账号或密码错误。");
                }
                if (!user.isActive()) {
                    throw new ApiException(403, "account_disabled", "该账号已被管理员禁用，请联系管理员。");
                }
                revoke(c, oldSession, oldRemember);
                if (remember) {
                    rememberToken = PasswordUtil.token();
                    rememberHash = PasswordUtil.digest(rememberToken);
                    sessionDao.insertRememberToken(c, rememberHash, user.id(), now + REMEMBER_SECONDS * 1000L);
                }
            }
            sessionDao.deleteSessionOrExpired(c, PasswordUtil.digest(oldSession), now);
            sessionDao.deleteExpiredRememberTokens(c, now);
            String sessionToken = PasswordUtil.token();
            String csrf = PasswordUtil.token();
            long expiry = now + SESSION_SECONDS * 1000L;
            String sessionHash = PasswordUtil.digest(sessionToken);
            sessionDao.insertSession(c, sessionHash, user.id(), csrf, expiry, rememberHash);
            return new Issued(new Identity(user, csrf, expiry, sessionHash, rememberHash), sessionToken, rememberToken);
        });
    }

    private void revoke(Connection c, String session, String remember) throws SQLException {
        String sessionHash = PasswordUtil.digest(session);
        String associated = sessionDao.findRememberHashBySession(c, sessionHash);
        sessionDao.deleteRememberTokens(c, associated, PasswordUtil.digest(remember));
        sessionDao.deleteSession(c, sessionHash);
    }

    public void remove(String session, String remember) throws SQLException {
        db.write(c -> {
            revoke(c, session, remember);
            return null;
        });
    }

    public void changePassword(String userId, String oldPassword, String newPassword) throws SQLException {
        if (!PasswordUtil.validNewPassword(newPassword)) {
            throw new ApiException(400, "weak_password", PasswordUtil.passwordHint());
        }
        if (oldPassword.equals(newPassword)) {
            throw new ApiException(400, "same_password", "新密码不能与当前密码相同。");
        }
        db.write(c -> {
            String currentHash = userDao.findPasswordHashById(c, userId);
            if (currentHash == null || !PasswordUtil.verifyPassword(oldPassword, currentHash)) {
                throw new ApiException(400, "wrong_password", "当前密码不正确，请重新输入。");
            }
            userDao.updatePasswordHash(c, userId, PasswordUtil.hashPassword(newPassword));
            return null;
        });
    }
}
