package com.artsync.security;

import com.artsync.domain.user.Role;
import com.artsync.domain.user.User;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.user.OAuth2User;

public record AppPrincipal(Long userId, Role role, String kakaoId, String nickname, Long kakaoBindingId)
        implements OAuth2User, Serializable {

    public static AppPrincipal local(User user) {
        return new AppPrincipal(user.getId(), user.getRole(), null, user.getName(), null);
    }

    public static AppPrincipal kakao(String kakaoId, String nickname, User user) {
        return kakao(kakaoId, nickname, user, null);
    }

    public static AppPrincipal kakao(String kakaoId, String nickname, User user, Long bindingId) {
        return new AppPrincipal(user == null ? null : user.getId(),
                user == null ? null : user.getRole(), kakaoId, nickname, bindingId);
    }

    public boolean pending() {
        return userId == null;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority(pending() ? "ROLE_OAUTH_PENDING" : "ROLE_" + role.name()));
    }

    @Override
    public Map<String, Object> getAttributes() {
        return Map.of("id", kakaoId == null ? userId.toString() : kakaoId);
    }

    @Override
    public String getName() {
        return kakaoId == null ? "local:" + userId : "kakao:" + kakaoId;
    }
}
