package com.artsync.domain.spacemember;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SpaceMemberMonthlyLimitRepository extends JpaRepository<SpaceMemberMonthlyLimit, Long> {

    Optional<SpaceMemberMonthlyLimit> findBySpaceIdAndMemberIdAndLimitYearAndLimitMonth(
            Long spaceId,
            Long memberId,
            int limitYear,
            int limitMonth);

    boolean existsBySpaceIdAndMemberId(Long spaceId, Long memberId);

    void deleteBySpaceIdAndMemberId(Long spaceId, Long memberId);
}
