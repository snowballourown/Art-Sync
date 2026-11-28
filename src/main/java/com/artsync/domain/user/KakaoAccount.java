package com.artsync.domain.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "kakao_accounts")
public class KakaoAccount {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 32)
    private String kakaoId;

    @Column(nullable = false, unique = true)
    private Long userId;

    protected KakaoAccount() {}

    public KakaoAccount(String kakaoId, Long userId) {
        this.kakaoId = kakaoId;
        this.userId = userId;
    }

    public Long getId() {
        return id;
    }

    public String getKakaoId() {
        return kakaoId;
    }

    public Long getUserId() {
        return userId;
    }
}
