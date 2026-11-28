package com.artsync.service;

import com.artsync.security.AppPrincipal;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Service;

@Service
public class KakaoUnlinkService {
    private final KakaoAccountService accounts;
    private final SessionRegistry sessions;

    public KakaoUnlinkService(KakaoAccountService accounts, SessionRegistry sessions) {
        this.accounts = accounts;
        this.sessions = sessions;
    }

    public void unlink(String kakaoId) {
        // Expire sessions even if DB cleanup fails; repeat after the transaction completes.
        expireSessions(kakaoId);
        try {
            accounts.unlink(kakaoId);
        } finally {
            expireSessions(kakaoId);
        }
    }

    private void expireSessions(String kakaoId) {
        for (Object principal : sessions.getAllPrincipals()) {
            if (principal instanceof AppPrincipal user && kakaoId.equals(user.kakaoId())) {
                sessions.getAllSessions(principal, false).forEach(session -> session.expireNow());
            }
        }
    }
}
