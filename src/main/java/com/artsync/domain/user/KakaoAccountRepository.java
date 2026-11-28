package com.artsync.domain.user;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KakaoAccountRepository extends JpaRepository<KakaoAccount, Long> {
    Optional<KakaoAccount> findByKakaoId(String kakaoId);
    boolean existsByUserId(Long userId);
}
