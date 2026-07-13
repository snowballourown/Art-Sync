package com.artsync.service;

import com.artsync.domain.reservation.ReservationRepository;
import com.artsync.domain.reservation.ReservationStatus;
import com.artsync.domain.slot.SlotStatus;
import com.artsync.domain.slot.TimeSlot;
import com.artsync.domain.slot.TimeSlotRepository;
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
import static org.mockito.BDDMockito.*;
import static org.mockito.Mockito.mock;

@ExtendWith(MockitoExtension.class)
class SpaceMemberServiceTest {

    @Mock
    private SpaceMemberRepository spaceMemberRepository;

    @Mock
    private SpaceMemberMonthlyLimitRepository monthlyLimitRepository;

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private TimeSlotRepository timeSlotRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SpaceService spaceService;

    @InjectMocks
    private SpaceMemberService spaceMemberService;

    private static final Long SPACE_ID = 20L;
    private static final Long MEMBER_ID = 30L;

    @Test
    @DisplayName("참여자 삭제는 수업 예약, 월별 한도, 등록 정보를 정리하고 슬롯 상태를 갱신한다")
    void removeMember_deletesMemberDataAndRefreshesSlotStatus() {
        Long teacherId = 10L;
        Long slotId = 100L;
        SpaceMember member = new SpaceMember(SPACE_ID, MEMBER_ID, 4);
        TimeSlot slot = mock(TimeSlot.class);

        given(spaceMemberRepository.findBySpaceIdAndMemberId(SPACE_ID, MEMBER_ID))
                .willReturn(Optional.of(member));
        given(reservationRepository.findSlotIdsByMemberIdAndSpaceId(MEMBER_ID, SPACE_ID))
                .willReturn(List.of(slotId));
        given(timeSlotRepository.findAllById(List.of(slotId)))
                .willReturn(List.of(slot));
        given(slot.getId()).willReturn(slotId);
        given(slot.getCapacity()).willReturn(4);
        given(slot.getStatus()).willReturn(SlotStatus.FULL);
        given(reservationRepository.countBySlotIdAndStatus(slotId, ReservationStatus.CONFIRMED))
                .willReturn(2L);

        spaceMemberService.removeMember(teacherId, SPACE_ID, MEMBER_ID);

        then(spaceService).should().requireOwner(teacherId, SPACE_ID);
        then(reservationRepository).should().deleteByMemberIdAndSpaceId(MEMBER_ID, SPACE_ID);
        then(monthlyLimitRepository).should().deleteBySpaceIdAndMemberId(SPACE_ID, MEMBER_ID);
        then(spaceMemberRepository).should().deleteBySpaceIdAndMemberId(SPACE_ID, MEMBER_ID);
        then(slot).should().markAvailable();
    }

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

    @Test
    @DisplayName("다음 달 납부완료를 누르면 한도를 충전하고 완료 상태로 표시한다")
    void completeNextMonthPayment_addsLimitAndMarksPaymentCompleted() {
        Long teacherId = 10L;
        SpaceMember member = new SpaceMember(SPACE_ID, MEMBER_ID, 4);
        YearMonth nextMonth = YearMonth.now().plusMonths(1);
        SpaceMemberMonthlyLimit nextLimit = new SpaceMemberMonthlyLimit(
                SPACE_ID,
                MEMBER_ID,
                nextMonth.getYear(),
                nextMonth.getMonthValue(),
                0);

        given(spaceMemberRepository.findBySpaceIdAndMemberId(SPACE_ID, MEMBER_ID))
                .willReturn(Optional.of(member));
        given(monthlyLimitRepository.existsBySpaceIdAndMemberId(SPACE_ID, MEMBER_ID))
                .willReturn(true);
        given(monthlyLimitRepository.findBySpaceIdAndMemberIdAndLimitYearAndLimitMonth(
                SPACE_ID,
                MEMBER_ID,
                nextMonth.getYear(),
                nextMonth.getMonthValue()))
                .willReturn(Optional.of(nextLimit));

        boolean completed = spaceMemberService.completeNextMonthPayment(teacherId, SPACE_ID, MEMBER_ID, 4);

        assertThat(completed).isTrue();
        assertThat(nextLimit.getLimitCount()).isEqualTo(4);
        assertThat(nextLimit.isPaymentCompleted()).isTrue();
        assertThat(nextLimit.getPaymentLimitCount()).isEqualTo(4);
        assertThat(nextLimit.getPaymentCompletedAt()).isNotNull();
    }

    @Test
    @DisplayName("이미 납부완료된 다음 달은 다시 눌러도 중복 충전하지 않는다")
    void completeNextMonthPayment_doesNotAddLimitTwice() {
        Long teacherId = 10L;
        SpaceMember member = new SpaceMember(SPACE_ID, MEMBER_ID, 4);
        YearMonth nextMonth = YearMonth.now().plusMonths(1);
        SpaceMemberMonthlyLimit nextLimit = new SpaceMemberMonthlyLimit(
                SPACE_ID,
                MEMBER_ID,
                nextMonth.getYear(),
                nextMonth.getMonthValue(),
                0);
        nextLimit.completePaymentWithLimit(4);

        given(spaceMemberRepository.findBySpaceIdAndMemberId(SPACE_ID, MEMBER_ID))
                .willReturn(Optional.of(member));
        given(monthlyLimitRepository.existsBySpaceIdAndMemberId(SPACE_ID, MEMBER_ID))
                .willReturn(true);
        given(monthlyLimitRepository.findBySpaceIdAndMemberIdAndLimitYearAndLimitMonth(
                SPACE_ID,
                MEMBER_ID,
                nextMonth.getYear(),
                nextMonth.getMonthValue()))
                .willReturn(Optional.of(nextLimit));

        boolean completed = spaceMemberService.completeNextMonthPayment(teacherId, SPACE_ID, MEMBER_ID, 4);

        assertThat(completed).isFalse();
        assertThat(nextLimit.getLimitCount()).isEqualTo(4);
        assertThat(nextLimit.isPaymentCompleted()).isTrue();
    }

    @Test
    @DisplayName("다음 달 납부완료 취소는 완료 상태와 충전한 한도를 되돌린다")
    void cancelNextMonthPayment_revertsPaymentCompletionAndChargedLimit() {
        Long teacherId = 10L;
        SpaceMember member = new SpaceMember(SPACE_ID, MEMBER_ID, 4);
        YearMonth nextMonth = YearMonth.now().plusMonths(1);
        SpaceMemberMonthlyLimit nextLimit = new SpaceMemberMonthlyLimit(
                SPACE_ID,
                MEMBER_ID,
                nextMonth.getYear(),
                nextMonth.getMonthValue(),
                2);
        nextLimit.completePaymentWithLimit(4);

        given(spaceMemberRepository.findBySpaceIdAndMemberId(SPACE_ID, MEMBER_ID))
                .willReturn(Optional.of(member));
        given(monthlyLimitRepository.findBySpaceIdAndMemberIdAndLimitYearAndLimitMonth(
                SPACE_ID,
                MEMBER_ID,
                nextMonth.getYear(),
                nextMonth.getMonthValue()))
                .willReturn(Optional.of(nextLimit));

        boolean cancelled = spaceMemberService.cancelNextMonthPayment(teacherId, SPACE_ID, MEMBER_ID);

        assertThat(cancelled).isTrue();
        assertThat(nextLimit.getLimitCount()).isEqualTo(2);
        assertThat(nextLimit.isPaymentCompleted()).isFalse();
        assertThat(nextLimit.getPaymentLimitCount()).isZero();
        assertThat(nextLimit.getPaymentCompletedAt()).isNull();
    }
}
