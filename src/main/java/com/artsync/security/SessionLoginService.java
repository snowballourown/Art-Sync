package com.artsync.security;

import com.artsync.domain.user.User;
import com.artsync.domain.user.KakaoAccountRepository;
import com.artsync.common.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.RegisterSessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Service;

@Service
public class SessionLoginService {
    private final SecurityContextRepository contexts;
    private final SessionAuthenticationStrategy sessions;
    private final SessionRegistry registry;
    private final KakaoAccountRepository accounts;

    public SessionLoginService(SecurityContextRepository contexts, CsrfTokenRepository csrfTokens,
                                SessionRegistry registry, KakaoAccountRepository accounts) {
        this.contexts = contexts;
        this.registry = registry;
        this.accounts = accounts;
        this.sessions = new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(csrfTokens),
                new RegisterSessionAuthenticationStrategy(registry)));
    }

    public void signIn(User user, HttpServletRequest request, HttpServletResponse response) {
        signIn(AppPrincipal.local(user), request, response);
    }

    public void signInKakao(User user, String kakaoId, HttpServletRequest request, HttpServletResponse response) {
        var binding = accounts.findByKakaoId(kakaoId).filter(account -> user.getId().equals(account.getUserId()))
                .orElseThrow(() -> new BusinessException("카카오 연결 상태가 변경되었습니다. 다시 로그인해 주세요."));
        signIn(AppPrincipal.kakao(kakaoId, user.getName(), user, binding.getId()), request, response);
    }

    private void signIn(AppPrincipal principal, HttpServletRequest request, HttpServletResponse response) {
        String previousId = request.getSession(false) == null ? null : request.getSession(false).getId();
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities());
        sessions.onAuthentication(authentication, request, response);
        if (previousId != null && !previousId.equals(request.getSession().getId())) {
            registry.removeSessionInformation(previousId);
        }
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }
}
