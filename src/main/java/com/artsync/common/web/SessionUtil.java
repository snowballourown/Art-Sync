package com.artsync.common.web;

import com.artsync.common.exception.BusinessException;
import com.artsync.domain.user.Role;
import com.artsync.security.AppPrincipal;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 기존 컨트롤러에서 Spring Security의 세션 인증 정보를 조회하는 어댑터.
 */
public final class SessionUtil {

    private SessionUtil() {}

    /** 현재 로그인한 사용자 id. 비로그인 시 예외. */
    public static Long currentUserId(HttpSession session) {
        return principal().userId();
    }

    private static AppPrincipal principal() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AppPrincipal user) || user.pending()) {
            throw new BusinessException("로그인이 필요합니다.");
        }
        return user;
    }

    /** 현재 세션 역할 반환. 로그인 안 됐거나 역할이 없으면 예외. */
    public static SessionRole currentRole(HttpSession session) {
        return principal().role() == Role.TEACHER ? SessionRole.TEACHER : SessionRole.PARTICIPANT;
    }

    /**
     * 현재 세션이 선생님 역할인지 검증한다.
     * 선생님이 아니면 BusinessException.
     */
    public static void requireTeacher(HttpSession session) {
        if (currentRole(session) != SessionRole.TEACHER) {
            throw new BusinessException("선생님으로 로그인한 경우에만 사용할 수 있는 기능입니다.");
        }
    }

    /** 현재 세션이 선생님인지 여부 (boolean) */
    public static boolean isTeacher(HttpSession session) {
        try {
            return currentRole(session) == SessionRole.TEACHER;
        } catch (Exception e) {
            return false;
        }
    }
}
