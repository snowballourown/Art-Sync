package com.artsync.controller;

import com.artsync.common.web.SessionRole;
import com.artsync.domain.user.Role;
import com.artsync.domain.user.User;
import com.artsync.dto.UserResponse;
import com.artsync.security.AppPrincipal;
import com.artsync.security.SessionLoginService;
import com.artsync.service.KakaoAccountService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class KakaoAuthController {
    private final KakaoAccountService accounts;
    private final SessionLoginService sessions;
    private final ObjectProvider<ClientRegistrationRepository> clients;

    public KakaoAuthController(KakaoAccountService accounts, SessionLoginService sessions,
                               ObjectProvider<ClientRegistrationRepository> clients) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.clients = clients;
    }

    @GetMapping("/providers")
    public Providers providers() {
        var repository = clients.getIfAvailable();
        return new Providers(repository != null && repository.findByRegistrationId("kakao") != null);
    }

    @GetMapping("/kakao/pending")
    public PendingProfile pending(@AuthenticationPrincipal AppPrincipal principal) {
        return new PendingProfile(principal.nickname());
    }

    @GetMapping("/kakao/status")
    public LinkStatus status(@AuthenticationPrincipal AppPrincipal principal) {
        return new LinkStatus(accounts.isLinked(principal.userId()));
    }

    @PostMapping("/kakao/signup")
    public UserResponse signup(@AuthenticationPrincipal AppPrincipal principal,
                               @Valid @RequestBody ProfileRequest body,
                               HttpServletRequest request, HttpServletResponse response) {
        User user = accounts.register(principal.kakaoId(), body.name(), body.phone());
        return signIn(user, principal.kakaoId(), request, response);
    }

    @PostMapping("/kakao/link")
    public UserResponse link(@AuthenticationPrincipal AppPrincipal principal,
                             @Valid @RequestBody LinkRequest body,
                             HttpServletRequest request, HttpServletResponse response) {
        User user = accounts.link(principal.kakaoId(), body.loginId(), body.password());
        return signIn(user, principal.kakaoId(), request, response);
    }

    private UserResponse signIn(User user, String kakaoId, HttpServletRequest request, HttpServletResponse response) {
        sessions.signInKakao(user, kakaoId, request, response);
        return UserResponse.from(user, user.getRole() == Role.TEACHER
                ? SessionRole.TEACHER : SessionRole.PARTICIPANT);
    }

    public record Providers(boolean kakao) {}
    public record PendingProfile(String nickname) {}
    public record LinkStatus(boolean linked) {}
    public record ProfileRequest(@NotBlank @Size(max = 50) String name,
                                 @NotBlank @Size(max = 30) String phone) {}
    public record LinkRequest(@NotBlank @Size(max = 50) String loginId,
                              @NotBlank @Size(max = 200) String password) {}
}
