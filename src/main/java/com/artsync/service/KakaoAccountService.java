package com.artsync.service;

import com.artsync.common.exception.BusinessException;
import com.artsync.domain.user.KakaoAccount;
import com.artsync.domain.user.KakaoAccountRepository;
import com.artsync.domain.user.Role;
import com.artsync.domain.user.User;
import com.artsync.domain.user.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class KakaoAccountService {
    private final KakaoAccountRepository accounts;
    private final UserRepository users;
    private final UserService userService;
    private final PasswordEncoder passwords;

    public KakaoAccountService(KakaoAccountRepository accounts, UserRepository users,
                               UserService userService, PasswordEncoder passwords) {
        this.accounts = accounts;
        this.users = users;
        this.userService = userService;
        this.passwords = passwords;
    }

    public Optional<User> findLinkedUser(String kakaoId) {
        return accounts.findByKakaoId(kakaoId).map(account -> userService.getById(account.getUserId()));
    }

    public Optional<LoginIdentity> findLoginIdentity(String kakaoId) {
        return accounts.findByKakaoId(kakaoId).map(account ->
                new LoginIdentity(userService.getById(account.getUserId()), account.getId()));
    }

    public record LoginIdentity(User user, Long bindingId) {}

    public boolean isLinked(Long userId) {
        return accounts.existsByUserId(userId);
    }

    @Transactional
    public void unlink(String kakaoId) {
        accounts.findByKakaoId(kakaoId).ifPresent(accounts::delete);
        accounts.flush();
    }

    @Transactional
    public User register(String kakaoId, String name, String phone) {
        var existing = findLinkedUser(kakaoId);
        if (existing.isPresent()) {
            return existing.get();
        }
        String normalizedName = name.trim();
        String normalizedPhone = phone.replaceAll("[\\s()-]", "");
        if (normalizedName.isBlank() || normalizedName.length() > 50
                || !normalizedPhone.matches("[0-9]{10,11}")) {
            throw new BusinessException("이름과 연락처를 확인해 주세요.");
        }

        // Preserve existing users' non-null columns without assigning a usable local password.
        User user = users.saveAndFlush(new User("kakao_" + UUID.randomUUID(),
                passwords.encode(UUID.randomUUID().toString()), normalizedName, normalizedPhone,
                null, null, Role.PARTICIPANT));
        accounts.saveAndFlush(new KakaoAccount(kakaoId, user.getId()));
        return user;
    }

    @Transactional
    public User link(String kakaoId, String loginId, String password) {
        User user = userService.authenticate(loginId.trim(), password);
        var existing = accounts.findByKakaoId(kakaoId);
        if (existing.isPresent()) {
            if (!existing.get().getUserId().equals(user.getId())) {
                throw new BusinessException("이미 다른 회원에게 연결된 카카오 계정입니다.");
            }
            return user;
        }
        if (accounts.existsByUserId(user.getId())) {
            throw new BusinessException("이 회원에게는 다른 카카오 계정이 연결되어 있습니다.");
        }
        accounts.saveAndFlush(new KakaoAccount(kakaoId, user.getId()));
        return user;
    }
}
