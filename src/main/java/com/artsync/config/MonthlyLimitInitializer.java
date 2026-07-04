package com.artsync.config;

import com.artsync.domain.spacemember.SpaceMember;
import com.artsync.domain.spacemember.SpaceMemberMonthlyLimit;
import com.artsync.domain.spacemember.SpaceMemberMonthlyLimitRepository;
import com.artsync.domain.spacemember.SpaceMemberRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;

/**
 * 기존 참여자의 현재 달 한도를 월별 수동 충전 기록으로 옮긴다.
 */
@Component
public class MonthlyLimitInitializer {

    private final SpaceMemberRepository spaceMemberRepository;
    private final SpaceMemberMonthlyLimitRepository monthlyLimitRepository;

    public MonthlyLimitInitializer(SpaceMemberRepository spaceMemberRepository,
                                   SpaceMemberMonthlyLimitRepository monthlyLimitRepository) {
        this.spaceMemberRepository = spaceMemberRepository;
        this.monthlyLimitRepository = monthlyLimitRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seedCurrentMonthlyLimits() {
        YearMonth currentMonth = YearMonth.now();
        for (SpaceMember member : spaceMemberRepository.findAll()) {
            if (monthlyLimitRepository.existsBySpaceIdAndMemberId(member.getSpaceId(), member.getMemberId())) {
                continue;
            }
            monthlyLimitRepository.save(new SpaceMemberMonthlyLimit(
                    member.getSpaceId(),
                    member.getMemberId(),
                    currentMonth.getYear(),
                    currentMonth.getMonthValue(),
                    member.getMonthlyLimit()));
        }
    }
}
