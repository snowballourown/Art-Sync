package com.artsync.service;

import com.artsync.domain.reservation.ReservationRepository;
import com.artsync.domain.reservation.ReservationStatus;
import com.artsync.domain.spacemember.SpaceMember;
import com.artsync.domain.spacemember.SpaceMemberMonthlyLimit;
import com.artsync.domain.spacemember.SpaceMemberMonthlyLimitRepository;
import com.artsync.domain.spacemember.SpaceMemberRepository;
import com.artsync.domain.user.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class SpaceMemberServiceTest {

    @Mock
    private SpaceMemberRepository spaceMemberRepository;

    @Mock
    private SpaceMemberMonthlyLimitRepository monthlyLimitRepository;

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SpaceService spaceService;

    @InjectMocks
    private SpaceMemberService spaceMemberService;

    private static final Long SPACE_ID = 20L;
    private static final Long MEMBER_ID = 30L;

    @Test
    @DisplayName("지정 월 한도는 수동 충전 한도에 직전 달 미사용 횟수를 더한다")
    void getEffectiveMonthlyLimit_includesCarryoverFromPreviousMonth() {
        SpaceMember member = new SpaceMember(SPACE_ID, MEMBER_ID, 4);
        YearMonth targetMonth = YearMonth.now().plusMonths(1);
        YearMonth previousMonth = targetMonth.minusMonths(1);
        SpaceMemberMonthlyLimit targetLimit = new SpaceMemberMonthlyLimit(
                SPACE_ID,
                MEMBER_ID,
                targetMonth.getYear(),
                targetMonth.getMonthValue(),
                4);
        SpaceMemberMonthlyLimit previousLimit = new SpaceMemberMonthlyLimit(
                SPACE_ID,
                MEMBER_ID,
                previousMonth.getYear(),
                previousMonth.getMonthValue(),
                4);

        given(spaceMemberRepository.findBySpaceIdAndMemberId(SPACE_ID, MEMBER_ID))
                .willReturn(Optional.of(member));
        given(monthlyLimitRepository.findBySpaceIdAndMemberIdAndLimitYearAndLimitMonth(
                SPACE_ID,
                MEMBER_ID,
                targetMonth.getYear(),
                targetMonth.getMonthValue()))
                .willReturn(Optional.of(targetLimit));
        given(reservationRepository.countMonthlyByMemberAndSpace(
                MEMBER_ID,
                SPACE_ID,
                List.of(ReservationStatus.REQUESTED, ReservationStatus.CONFIRMED),
                previousMonth.getYear(),
                previousMonth.getMonthValue()))
                .willReturn(2L);
        given(monthlyLimitRepository.findBySpaceIdAndMemberIdAndLimitYearAndLimitMonth(
                SPACE_ID,
                MEMBER_ID,
                previousMonth.getYear(),
                previousMonth.getMonthValue()))
                .willReturn(Optional.of(previousLimit));

        int carryover = spaceMemberService.getCarryover(MEMBER_ID, SPACE_ID, targetMonth);
        int effectiveLimit = spaceMemberService.getEffectiveMonthlyLimit(MEMBER_ID, SPACE_ID, targetMonth);

        assertThat(carryover).isEqualTo(2);
        assertThat(effectiveLimit).isEqualTo(6);
    }

    @Test
    @DisplayName("월별 충전을 시작한 참여자는 다음 달 한도가 자동으로 추가되지 않는다")
    void getEffectiveMonthlyLimit_doesNotAutoAddBaseLimitAfterManualMonthlyLimitsStart() {
        SpaceMember member = new SpaceMember(SPACE_ID, MEMBER_ID, 4);
        YearMonth currentMonth = YearMonth.now();
        YearMonth targetMonth = currentMonth.plusMonths(1);
        SpaceMemberMonthlyLimit currentLimit = new SpaceMemberMonthlyLimit(
                SPACE_ID,
                MEMBER_ID,
                currentMonth.getYear(),
                currentMonth.getMonthValue(),
                4);

        given(spaceMemberRepository.findBySpaceIdAndMemberId(SPACE_ID, MEMBER_ID))
                .willReturn(Optional.of(member));
        given(monthlyLimitRepository.findBySpaceIdAndMemberIdAndLimitYearAndLimitMonth(
                SPACE_ID,
                MEMBER_ID,
                targetMonth.getYear(),
                targetMonth.getMonthValue()))
                .willReturn(Optional.empty());
        given(monthlyLimitRepository.existsBySpaceIdAndMemberId(SPACE_ID, MEMBER_ID))
                .willReturn(true);
        given(reservationRepository.countMonthlyByMemberAndSpace(
                MEMBER_ID,
                SPACE_ID,
                List.of(ReservationStatus.REQUESTED, ReservationStatus.CONFIRMED),
                currentMonth.getYear(),
                currentMonth.getMonthValue()))
                .willReturn(4L);
        given(monthlyLimitRepository.findBySpaceIdAndMemberIdAndLimitYearAndLimitMonth(
                SPACE_ID,
                MEMBER_ID,
                currentMonth.getYear(),
                currentMonth.getMonthValue()))
                .willReturn(Optional.of(currentLimit));

        int carryover = spaceMemberService.getCarryover(MEMBER_ID, SPACE_ID, targetMonth);
        int effectiveLimit = spaceMemberService.getEffectiveMonthlyLimit(MEMBER_ID, SPACE_ID, targetMonth);

        assertThat(carryover).isZero();
        assertThat(effectiveLimit).isZero();
    }
}
