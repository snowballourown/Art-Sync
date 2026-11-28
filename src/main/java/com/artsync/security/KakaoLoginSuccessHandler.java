package com.artsync.security;

import com.artsync.domain.user.Role;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

@Component
public class KakaoLoginSuccessHandler implements AuthenticationSuccessHandler {
    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        AppPrincipal user = (AppPrincipal) authentication.getPrincipal();
        String destination = user.pending() ? "/oauth-onboarding.html"
                : user.role() == Role.TEACHER ? "/admin.html" : "/member.html";
        response.sendRedirect(destination);
    }
}
