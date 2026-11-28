package com.artsync.security;

import com.artsync.controller.KakaoUnlinkController;
import com.artsync.domain.reservation.Reservation;
import com.artsync.domain.reservation.ReservationRepository;
import com.artsync.domain.user.KakaoAccount;
import com.artsync.domain.user.KakaoAccountRepository;
import com.artsync.domain.user.Role;
import com.artsync.domain.user.User;
import com.artsync.domain.user.UserRepository;
import com.artsync.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"app.kakao-unlink.enabled=true", "app.kakao-unlink.app-id=12345",
        "app.kakao-unlink.admin-key=test-primary-admin-key"})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class KakaoUnlinkFlowTest {
    private static final String PATH = KakaoUnlinkController.PATH;
    private static final String AUTH = "KakaoAK test-primary-admin-key";
    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired KakaoAccountRepository accounts;
    @Autowired ReservationRepository reservations;
    @Autowired SessionRegistry sessions;

    @BeforeEach
    void resetData() {
        for (Object principal : sessions.getAllPrincipals()) {
            sessions.getAllSessions(principal, true)
                    .forEach(session -> sessions.removeSessionInformation(session.getSessionId()));
        }
        accounts.deleteAll();
        reservations.deleteAll();
        users.deleteAll();
    }

    @Test
    void authenticPostUnlinksAndExpiresKakaoSessionsButPreservesLocalSessionAndReservations() throws Exception {
        User teacher = member("teacher");
        Reservation reservation = reservations.saveAndFlush(new Reservation(100L, teacher.getId(), "keep"));
        var local = login("teacher");
        var pending = pending("1234");
        String previousId = pending.getId();
        var linked = (MockHttpSession) mvc.perform(post("/api/auth/kakao/link").session(pending).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"teacher\",\"password\":\"password123\"}"))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
        assertThat(sessions.getSessionInformation(previousId)).isNull();
        var linkedPrincipal = (AppPrincipal) sessions.getSessionInformation(linked.getId()).getPrincipal();
        assertThat(linkedPrincipal.kakaoId()).isEqualTo("1234");

        mvc.perform(post(PATH).header("Authorization", AUTH).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("app_id", "12345").param("user_id", "1234")
                        .param("referrer_type", "UNLINK_FROM_APPS"))
                .andExpect(status().isOk()).andExpect(header().doesNotExist("Set-Cookie"));

        assertThat(accounts.findByKakaoId("1234")).isEmpty();
        assertThat(sessions.getSessionInformation(linked.getId()).isExpired()).isTrue();
        assertThat(users.findById(teacher.getId())).isPresent();
        assertThat(reservations.findById(reservation.getId())).isPresent();
        mvc.perform(get("/api/auth/me").session(linked)).andExpect(status().isUnauthorized());
        assertThat(linked.isInvalid()).isTrue();
        mvc.perform(get("/api/auth/me").session(local)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(teacher.getId()));
    }

    @Test
    void pendingSessionsAreExpiredEvenWithoutADatabaseBinding() throws Exception {
        var target = pending("1234");
        var unrelated = pending("9999");
        mvc.perform(get(PATH).header("Authorization", AUTH).param("app_id", "12345").param("user_id", "1234"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/kakao/signup").session(target).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"회원\",\"phone\":\"01012345678\"}"))
                .andExpect(status().isUnauthorized());
        assertThat(users.count()).isZero();
        mvc.perform(get("/api/auth/kakao/pending").session(unrelated)).andExpect(status().isOk());
    }

    @Test
    void getAndRepeatedNotificationsAreIdempotent() throws Exception {
        User member = member("member");
        accounts.saveAndFlush(new KakaoAccount("1234", member.getId()));
        for (int i = 0; i < 2; i++) {
            mvc.perform(get(PATH).header("Authorization", AUTH)
                            .param("app_id", "12345").param("user_id", "1234"))
                    .andExpect(status().isOk());
        }
        assertThat(accounts.count()).isZero();
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void forgedAndWrongAppRequestsCannotExpireSessionsOrDeleteBindings() throws Exception {
        User member = member("member");
        accounts.saveAndFlush(new KakaoAccount("1234", member.getId()));
        var pending = pending("1234");
        mvc.perform(post(PATH).param("app_id", "12345").param("user_id", "1234"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(PATH).header("Authorization", "KakaoAK wrong-key")
                        .param("app_id", "12345").param("user_id", "1234"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(PATH).header("Authorization", AUTH)
                        .param("app_id", "99999").param("user_id", "1234"))
                .andExpect(status().isForbidden());
        assertThat(accounts.count()).isEqualTo(1);
        assertThat(sessions.getSessionInformation(pending.getId()).isExpired()).isFalse();
    }

    @Test
    void malformedAndDuplicateIdentifiersAreRejected() throws Exception {
        mvc.perform(post(PATH).header("Authorization", AUTH)
                        .param("app_id", "12345").param("user_id", "invalid"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PATH).header("Authorization", AUTH)
                        .param("app_id", "12345").param("user_id", "1234", "9999"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PATH).header("Authorization", AUTH).param("user_id", "1234"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void newSocialSignupSessionRemainsIdentifiableForUnlink() throws Exception {
        var pending = pending("1234");
        var signedUp = (MockHttpSession) mvc.perform(post("/api/auth/kakao/signup").session(pending).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"회원\",\"phone\":\"01012345678\"}"))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
        assertThat(((AppPrincipal) sessions.getSessionInformation(signedUp.getId()).getPrincipal()).kakaoId())
                .isEqualTo("1234");
        mvc.perform(post(PATH).header("Authorization", AUTH).param("app_id", "12345").param("user_id", "1234"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").session(signedUp)).andExpect(status().isUnauthorized());
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void expiredHtmlSessionReturnsToLoginAndLogoutRemovesRegistration() throws Exception {
        var expired = pending("1234");
        sessions.getSessionInformation(expired.getId()).expireNow();
        mvc.perform(get("/oauth-onboarding.html").session(expired))
                .andExpect(redirectedUrl("/index.html"));
        member("member");
        var local = login("member");
        String id = local.getId();
        assertThat(sessions.getSessionInformation(id)).isNotNull();
        mvc.perform(post("/api/auth/logout").session(local).with(csrf())).andExpect(status().isNoContent());
        assertThat(sessions.getSessionInformation(id)).isNull();
    }

    @Test
    void staleAuthenticationCannotSurviveRelinkEvenIfRegistryMissesTheSession() throws Exception {
        User member = member("member");
        KakaoAccount old = accounts.saveAndFlush(new KakaoAccount("1234", member.getId()));
        var stale = new MockHttpSession();
        var principal = AppPrincipal.kakao("1234", "회원", member, old.getId());
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "kakao"));
        stale.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        accounts.delete(old);
        accounts.flush();
        KakaoAccount replacement = accounts.saveAndFlush(new KakaoAccount("1234", member.getId()));
        assertThat(replacement.getId()).isNotEqualTo(old.getId());

        mvc.perform(get("/api/auth/me").session(stale)).andExpect(status().isUnauthorized());
        assertThat(stale.isInvalid()).isTrue();
        assertThat(accounts.count()).isEqualTo(1);
    }

    private User member(String loginId) {
        return userService.getById(userService.register(loginId, "password123", "회원", "01012345678",
                "Q01", "answer", Role.TEACHER));
    }

    private MockHttpSession login(String loginId) throws Exception {
        return (MockHttpSession) mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"" + loginId + "\",\"password\":\"password123\"}"))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }

    private MockHttpSession pending(String kakaoId) {
        var session = new MockHttpSession();
        var principal = AppPrincipal.kakao(kakaoId, "회원", null);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "kakao"));
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        sessions.registerNewSession(session.getId(), principal);
        return session;
    }
}
