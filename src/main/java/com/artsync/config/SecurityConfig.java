package com.artsync.config;

import com.artsync.common.exception.ErrorResponse;
import com.artsync.security.DiscardingAuthorizedClientRepository;
import com.artsync.security.KakaoLoginSuccessHandler;
import com.artsync.security.KakaoOAuth2UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

/**
 * 보안 설정.
 *
 * 인증은 Spring Security, 공간별 소유권 검사는 기존 서비스 계층에서 처리한다.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment,
            SecurityContextRepository contexts, CsrfTokenRepository csrfTokens, ObjectMapper mapper,
            ObjectProvider<ClientRegistrationRepository> clients, KakaoOAuth2UserService kakaoUsers,
            KakaoLoginSuccessHandler kakaoSuccess) throws Exception {
        boolean local = environment.acceptsProfiles(Profiles.of("local"));
        http
                .securityContext(context -> context.securityContextRepository(contexts))
                .requestCache(cache -> cache.disable())
                .csrf(csrf -> {
                    csrf.csrfTokenRepository(csrfTokens);
                    if (local) csrf.ignoringRequestMatchers("/h2-console/**");
                })
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers("/", "/index.html", "/app.js", "/style.css", "/icons/**",
                            "/manifest.webmanifest", "/service-worker.js", "/error",
                            "/oauth-onboarding.html", "/oauth-onboarding.js",
                            "/oauth2/**", "/login/oauth2/**").permitAll();
                    auth.requestMatchers("/api/auth/csrf", "/api/auth/providers", "/api/auth/login",
                            "/api/auth/signup", "/api/auth/find-login-id", "/api/auth/reset-password").permitAll();
                    auth.requestMatchers("/api/auth/kakao/pending", "/api/auth/kakao/signup",
                            "/api/auth/kakao/link").hasRole("OAUTH_PENDING");
                    auth.requestMatchers("/admin.html").hasRole("TEACHER");
                    auth.requestMatchers("/member.html").hasRole("PARTICIPANT");
                    auth.requestMatchers("/api/**").hasAnyRole("TEACHER", "PARTICIPANT");
                    if (local) auth.requestMatchers("/h2-console/**").permitAll();
                    auth.anyRequest().denyAll();
                })
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) -> {
                            if (request.getRequestURI().startsWith("/api/")) {
                                writeError(mapper, response, 401, "Unauthorized", "로그인이 필요합니다.");
                            } else {
                                response.sendRedirect("/index.html");
                            }
                        })
                        .accessDeniedHandler((request, response, exception) ->
                                writeError(mapper, response, 403, "Forbidden",
                                        "요청 권한 또는 보안 토큰을 확인해 주세요.")))
                .logout(logout -> logout.logoutUrl("/api/auth/logout")
                        .invalidateHttpSession(true).clearAuthentication(true).deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((request, response, authentication) -> response.setStatus(204)))
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));
        if (clients.getIfAvailable() != null) {
            http.oauth2Login(oauth -> oauth
                    .authorizedClientRepository(new DiscardingAuthorizedClientRepository())
                    .userInfoEndpoint(info -> info.userService(kakaoUsers))
                    .successHandler(kakaoSuccess)
                    .failureHandler((request, response, exception) ->
                            response.sendRedirect("/index.html?oauthError=kakao")));
        }
        return http.build();
    }

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public CsrfTokenRepository csrfTokenRepository() {
        return new HttpSessionCsrfTokenRepository();
    }

    private void writeError(ObjectMapper mapper, HttpServletResponse response, int status,
                            String error, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        mapper.writeValue(response.getWriter(), new ErrorResponse(status, error, message));
    }

    /**
     * 비밀번호 암호화에 사용. UserService 에서 주입받아 사용한다.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
