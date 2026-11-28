package com.artsync.security;

import com.artsync.service.KakaoAccountService;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

@Service
public class KakaoOAuth2UserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {
    private final KakaoAccountService accounts;
    private final OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate;

    @Autowired
    public KakaoOAuth2UserService(KakaoAccountService accounts) {
        this(accounts, new DefaultOAuth2UserService());
    }

    KakaoOAuth2UserService(KakaoAccountService accounts,
                           OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate) {
        this.accounts = accounts;
        this.delegate = delegate;
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) {
        if (!"kakao".equals(request.getClientRegistration().getRegistrationId())) {
            throw invalidUser();
        }
        OAuth2User remote = delegate.loadUser(request);
        Object id = remote.getAttribute("id");
        String kakaoId = id == null ? "" : id.toString();
        if (!kakaoId.matches("[1-9][0-9]{0,19}")) {
            throw invalidUser();
        }
        String nickname = "";
        Object account = remote.getAttribute("kakao_account");
        if (account instanceof Map<?, ?> values && values.get("profile") instanceof Map<?, ?> profile
                && profile.get("nickname") instanceof String value) {
            nickname = value.length() > 50 ? value.substring(0, 50) : value;
        }
        var identity = accounts.findLoginIdentity(kakaoId).orElse(null);
        return AppPrincipal.kakao(kakaoId, nickname, identity == null ? null : identity.user(),
                identity == null ? null : identity.bindingId());
    }

    private OAuth2AuthenticationException invalidUser() {
        return new OAuth2AuthenticationException(new OAuth2Error("invalid_user_info"),
                "Kakao account could not be verified.");
    }
}
