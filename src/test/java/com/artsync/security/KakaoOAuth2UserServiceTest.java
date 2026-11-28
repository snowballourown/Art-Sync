package com.artsync.security;

import com.artsync.domain.user.Role;
import com.artsync.domain.user.User;
import com.artsync.service.KakaoAccountService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class KakaoOAuth2UserServiceTest {
    private final KakaoAccountService accounts = mock(KakaoAccountService.class);
    @SuppressWarnings("unchecked")
    private final OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate = mock(OAuth2UserService.class);
    private KakaoOAuth2UserService service;
    private OAuth2UserRequest request;

    @BeforeEach
    void setUp() {
        service = new KakaoOAuth2UserService(accounts, delegate);
        var registration = ClientRegistration.withRegistrationId("kakao").clientId("test-client")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost/login/oauth2/code/kakao")
                .authorizationUri("https://kauth.kakao.com/oauth/authorize")
                .tokenUri("https://kauth.kakao.com/oauth/token")
                .userInfoUri("https://kapi.kakao.com/v2/user/me").userNameAttributeName("id").build();
        request = new OAuth2UserRequest(registration,
                new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "test-token", null, null));
    }

    @Test
    void newKakaoUserRemainsPendingAndDoesNotReceiveRemoteRoles() {
        when(delegate.loadUser(request)).thenReturn(remote(Map.of("id", 1234L,
                "kakao_account", Map.of("email", "same@example.com",
                        "profile", Map.of("nickname", "수강생")))));
        when(accounts.findLoginIdentity("1234")).thenReturn(Optional.empty());

        AppPrincipal result = (AppPrincipal) service.loadUser(request);

        assertThat(result.pending()).isTrue();
        assertThat(result.nickname()).isEqualTo("수강생");
        assertThat(result.getAuthorities()).extracting("authority").containsExactly("ROLE_OAUTH_PENDING");
        assertThat(result.getAttributes()).containsOnlyKeys("id");
        verify(accounts).findLoginIdentity("1234");
        verifyNoMoreInteractions(accounts);
    }

    @Test
    void linkedUserKeepsInternalIdAndDatabaseRole() {
        User teacher = new User("teacher", "hash", "선생님", "01012345678", null, null, Role.TEACHER);
        ReflectionTestUtils.setField(teacher, "id", 42L);
        when(delegate.loadUser(request)).thenReturn(remote(Map.of("id", 1234L)));
        when(accounts.findLoginIdentity("1234")).thenReturn(Optional.of(new KakaoAccountService.LoginIdentity(teacher, 7L)));

        AppPrincipal result = (AppPrincipal) service.loadUser(request);

        assertThat(result.userId()).isEqualTo(42L);
        assertThat(result.role()).isEqualTo(Role.TEACHER);
        assertThat(result.kakaoBindingId()).isEqualTo(7L);
        assertThat(result.nickname()).isEmpty();
        assertThat(result.getAuthorities()).extracting("authority").containsExactly("ROLE_TEACHER");
    }

    @Test
    void invalidProviderIdIsRejectedBeforeDatabaseLookup() {
        when(delegate.loadUser(request)).thenReturn(remote(Map.of("id", "invalid-id")));

        assertThatThrownBy(() -> service.loadUser(request)).isInstanceOf(OAuth2AuthenticationException.class);
        verifyNoInteractions(accounts);
    }

    private OAuth2User remote(Map<String, Object> attributes) {
        return new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_TEACHER")), attributes, "id");
    }
}
