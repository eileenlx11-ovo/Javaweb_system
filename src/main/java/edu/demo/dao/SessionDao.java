package edu.demo.dao;

import edu.demo.model.Identity;
import edu.demo.model.User;

/** 会话与保持登录令牌数据访问接口。 */
public interface SessionDao {
    Identity findActiveSession(String tokenHash, long now);

    User findRememberedUserForUpdate(String rememberTokenHash, long now);

    String findRememberHashBySession(String sessionTokenHash);

    void insertSession(String tokenHash, String userId, String csrfToken, long expiresAt, String rememberHash);

    void insertRememberToken(String tokenHash, String userId, long expiresAt);

    void deleteSession(String tokenHash);

    void deleteSessionOrExpired(String tokenHash, long now);

    void deleteRememberTokens(String hashA, String hashB);

    void deleteExpiredRememberTokens(long now);

    void deleteAllByUserId(String userId);
}
