package com.artsync.security;

import com.artsync.domain.user.KakaoAccount;
import com.artsync.domain.user.KakaoAccountRepository;
import com.artsync.domain.user.Role;
import com.artsync.domain.user.User;
import com.artsync.domain.user.UserRepository;
import com.artsync.domain.reservation.Reservation;
import com.artsync.domain.reservation.ReservationRepository;
import com.artsync.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Import(SecurityFlowTest.OAuthTestConfiguration.class)
class SecurityFlowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired KakaoAccountRepository accounts;
    @Autowired ReservationRepository reservations;

    @BeforeEach
    void resetData() {
        accounts.deleteAll();
        reservations.deleteAll();
        users.deleteAll();
    }

    @Test
    void providerStatusDoesNotExposeCredentials() throws Exception {
        mvc.perform(get("/api/auth/providers")).andExpect(status().isOk())
                .andExpect(content().json("{\"kakao\":true}", true));
    }

    @Test
    void anonymousAndLegacySessionsCannotAccessProtectedApis() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        var legacy = new MockHttpSession();
        legacy.setAttribute("LOGIN_USER_ID", 1L);
        legacy.setAttribute("SESSION_ROLE", "TEACHER");
        mvc.perform(get("/api/spaces/mine").session(legacy)).andExpect(status().isUnauthorized());
    }

    @Test
    void loginRequiresCsrfAndPreservesExistingMemberId() throws Exception {
        User member = member("member", Role.PARTICIPANT);
        String body = json.writeValueAsString(Map.of("loginId", "member", "password", "password123"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());

        MvcResult csrfResult = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
        JsonNode token = json.readTree(csrfResult.getResponse().getContentAsString());
        MockHttpSession session = (MockHttpSession) csrfResult.getRequest().getSession(false);
        String oldSessionId = session.getId();
        mvc.perform(post("/api/auth/login").session(session)
                        .header(token.get("headerName").asText(), token.get("token").asText())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(member.getId()));
        assertThat(session.getId()).isNotEqualTo(oldSessionId);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionRole").value("PARTICIPANT"));
        mvc.perform(get("/admin.html").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").session(session)
                        .header(token.get("headerName").asText(), token.get("token").asText()))
                .andExpect(status().isForbidden());
    }

    @Test
    void logoutInvalidatesSecuritySession() throws Exception {
        member("teacher", Role.TEACHER);
        MvcResult result = mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"teacher\",\"password\":\"password123\"}"))
                .andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        mvc.perform(post("/api/auth/logout").session(session).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void localSignupStillWorksWithCsrf() throws Exception {
        mvc.perform(post("/api/auth/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("loginId", "new-member", "password", "password123",
                                "name", "수강생", "phone", "01012345678", "securityQuestion", "Q01",
                                "securityAnswer", "answer", "role", "PARTICIPANT"))))
                .andExpect(status().isOk());
        assertThat(users.findByLoginId("new-member")).isPresent();
    }

    @Test
    void pendingKakaoUserCannotUseMemberApis() throws Exception {
        var auth = pending("1234");
        mvc.perform(get("/api/auth/kakao/pending").with(authentication(auth)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.nickname").value("수강생"));
        mvc.perform(get("/api/auth/me").with(authentication(auth))).andExpect(status().isForbidden());
        mvc.perform(get("/api/reservations").with(authentication(auth))).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/kakao/signup").with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"회원\",\"phone\":\"01012345678\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void kakaoSignupCreatesOnlyParticipantAndBecomesNormalSession() throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/kakao/signup").with(authentication(pending("1234")))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"수강생\",\"phone\":\"010-1234-5678\",\"role\":\"TEACHER\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sessionRole").value("PARTICIPANT"))
                .andReturn();
        Long id = accounts.findByKakaoId("1234").orElseThrow().getUserId();
        User user = users.findById(id).orElseThrow();
        assertThat(user.getRole()).isEqualTo(Role.PARTICIPANT);
        assertThat(user.getPhone()).isEqualTo("01012345678");
        assertThat(user.getSecurityAnswer()).isNull();
        mvc.perform(get("/api/auth/me").session((MockHttpSession) result.getRequest().getSession(false)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
    }

    @Test
    void signupRejectsInvalidPhoneAndDoesNotCreateAnAccount() throws Exception {
        mvc.perform(post("/api/auth/kakao/signup").with(authentication(pending("1234"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"회원\",\"phone\":\"abc\"}"))
                .andExpect(status().isBadRequest());
        assertThat(accounts.count()).isZero();
        assertThat(users.count()).isZero();
    }

    @Test
    void linkingRequiresExistingPasswordAndPreservesTeacherIdentity() throws Exception {
        User teacher = member("teacher", Role.TEACHER);
        Reservation reservation = reservations.saveAndFlush(new Reservation(100L, teacher.getId(), "keep"));
        mvc.perform(post("/api/auth/kakao/link").with(authentication(pending("1234"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"teacher\",\"password\":\"wrong\"}"))
                .andExpect(status().isBadRequest());
        assertThat(accounts.count()).isZero();

        mvc.perform(post("/api/auth/kakao/link").with(authentication(pending("1234"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"teacher\",\"password\":\"password123\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(teacher.getId()))
                .andExpect(jsonPath("$.sessionRole").value("TEACHER"));
        assertThat(accounts.findByKakaoId("1234").orElseThrow().getUserId()).isEqualTo(teacher.getId());
        assertThat(users.count()).isEqualTo(1);
        assertThat(reservations.findById(reservation.getId())).isPresent()
                .get().extracting(Reservation::getMemberId).isEqualTo(teacher.getId());
    }

    @Test
    void databaseRejectsDuplicateKakaoIdsAndDuplicateUserBindings() {
        User first = member("first", Role.PARTICIPANT);
        User second = member("second", Role.PARTICIPANT);
        accounts.saveAndFlush(new KakaoAccount("1234", first.getId()));
        assertThatThrownBy(() -> accounts.saveAndFlush(new KakaoAccount("1234", second.getId())))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(() -> accounts.saveAndFlush(new KakaoAccount("9999", first.getId())))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(accounts.count()).isEqualTo(1);
    }

    @Test
    void existingBindingsCannotBeTakenOver() throws Exception {
        User first = member("first", Role.PARTICIPANT);
        member("second", Role.PARTICIPANT);
        accounts.saveAndFlush(new KakaoAccount("1234", first.getId()));
        mvc.perform(post("/api/auth/kakao/link").with(authentication(pending("1234"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"second\",\"password\":\"password123\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/kakao/link").with(authentication(pending("9999"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"first\",\"password\":\"password123\"}"))
                .andExpect(status().isBadRequest());
        assertThat(accounts.count()).isEqualTo(1);
    }

    @Test
    void repeatedPendingSignupDoesNotDuplicateMember() throws Exception {
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/auth/kakao/signup").with(authentication(pending("1234"))).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"회원\",\"phone\":\"01012345678\"}"))
                    .andExpect(status().isOk());
        }
        assertThat(users.count()).isEqualTo(1);
        assertThat(accounts.count()).isEqualTo(1);
    }

    @Test
    void realAuthorizationRequestIncludesStateAndRejectsMismatchedCallback() throws Exception {
        MvcResult start = mvc.perform(get("/oauth2/authorization/kakao"))
                .andExpect(status().is3xxRedirection()).andReturn();
        String location = start.getResponse().getRedirectedUrl();
        assertThat(location).startsWith("https://kauth.kakao.com/oauth/authorize?")
                .contains("state=", "client_id=test-client");
        mvc.perform(get("/login/oauth2/code/kakao")
                        .session((MockHttpSession) start.getRequest().getSession(false))
                        .param("code", "not-used").param("state", "invalid-state"))
                .andExpect(redirectedUrl("/index.html?oauthError=kakao"));
    }

    private User member(String loginId, Role role) {
        Long id = userService.register(loginId, "password123", "회원", "01012345678", "Q01", "answer", role);
        return userService.getById(id);
    }

    private OAuth2AuthenticationToken pending(String id) {
        var principal = AppPrincipal.kakao(id, "수강생", null);
        return new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "kakao");
    }

    @TestConfiguration
    static class OAuthTestConfiguration {
        @Bean
        ClientRegistrationRepository testClients() {
            return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("kakao")
                    .clientId("test-client").clientSecret("test-secret")
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .redirectUri("http://localhost/login/oauth2/code/kakao")
                    .authorizationUri("https://kauth.kakao.com/oauth/authorize")
                    .tokenUri("https://kauth.kakao.com/oauth/token")
                    .userInfoUri("https://kapi.kakao.com/v2/user/me")
                    .userNameAttributeName("id").scope("profile_nickname").build());
        }
    }
}
