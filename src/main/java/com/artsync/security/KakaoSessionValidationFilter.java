package com.artsync.security;

import com.artsync.common.exception.ErrorResponse;
import com.artsync.domain.user.KakaoAccountRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.filter.OncePerRequestFilter;

public class KakaoSessionValidationFilter extends OncePerRequestFilter {
    private final KakaoAccountRepository accounts;
    private final SessionRegistry sessions;
    private final ObjectMapper json;

    public KakaoSessionValidationFilter(KakaoAccountRepository accounts, SessionRegistry sessions, ObjectMapper json) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.json = json;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AppPrincipal user
                && !user.pending() && user.kakaoId() != null) {
            // A newly created binding must never reactivate a session from an older binding.
            var binding = user.kakaoBindingId() == null ? null : accounts.findById(user.kakaoBindingId()).orElse(null);
            if (binding == null || !user.kakaoId().equals(binding.getKakaoId())
                    || !user.userId().equals(binding.getUserId())) {
                var session = request.getSession(false);
                if (session != null) sessions.removeSessionInformation(session.getId());
                new SecurityContextLogoutHandler().logout(request, response, auth);
                if (request.getRequestURI().startsWith("/api/")) {
                    response.setStatus(401);
                    response.setContentType("application/json");
                    response.setCharacterEncoding("UTF-8");
                    json.writeValue(response.getWriter(), new ErrorResponse(401, "Unauthorized", "로그인이 필요합니다."));
                } else {
                    response.sendRedirect("/index.html");
                }
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
