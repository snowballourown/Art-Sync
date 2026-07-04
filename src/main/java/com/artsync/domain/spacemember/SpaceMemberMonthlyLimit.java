package com.artsync.domain.spacemember;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * 참여자별 특정 월에 충전된 수업 신청 한도.
 */
@Entity
@Table(name = "space_member_monthly_limits",
       uniqueConstraints = @UniqueConstraint(columnNames = {"space_id", "member_id", "limit_year", "limit_month"}))
public class SpaceMemberMonthlyLimit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "space_id", nullable = false)
    private Long spaceId;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "limit_year", nullable = false)
    private int limitYear;

    @Column(name = "limit_month", nullable = false)
    private int limitMonth;

    @Column(name = "limit_count", nullable = false)
    private int limitCount;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    protected SpaceMemberMonthlyLimit() {}

    public SpaceMemberMonthlyLimit(Long spaceId, Long memberId, int limitYear, int limitMonth, int limitCount) {
        validateLimit(limitCount);
        this.spaceId = spaceId;
        this.memberId = memberId;
        this.limitYear = limitYear;
        this.limitMonth = limitMonth;
        this.limitCount = limitCount;
        this.updatedAt = LocalDateTime.now();
    }

    public void updateLimit(int limitCount) {
        validateLimit(limitCount);
        this.limitCount = limitCount;
        this.updatedAt = LocalDateTime.now();
    }

    public void addLimit(int amount) {
        if (amount <= 0) throw new IllegalArgumentException("추가할 한도는 1 이상이어야 합니다.");
        this.limitCount += amount;
        this.updatedAt = LocalDateTime.now();
    }

    private static void validateLimit(int limitCount) {
        if (limitCount < 0) throw new IllegalArgumentException("한도는 0 이상이어야 합니다.");
    }

    public Long getId() { return id; }
    public Long getSpaceId() { return spaceId; }
    public Long getMemberId() { return memberId; }
    public int getLimitYear() { return limitYear; }
    public int getLimitMonth() { return limitMonth; }
    public int getLimitCount() { return limitCount; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
