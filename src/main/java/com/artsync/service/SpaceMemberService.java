package com.artsync.service;

import com.artsync.common.exception.NotFoundException;
import com.artsync.common.exception.BusinessException;
import com.artsync.domain.reservation.ReservationRepository;
import com.artsync.domain.reservation.ReservationStatus;
import com.artsync.domain.space.Space;
import com.artsync.domain.slot.SlotStatus;
import com.artsync.domain.slot.TimeSlot;
import com.artsync.domain.slot.TimeSlotRepository;
import com.artsync.domain.spacemember.SpaceMember;
import com.artsync.domain.spacemember.SpaceMemberMonthlyLimit;
import com.artsync.domain.spacemember.SpaceMemberMonthlyLimitRepository;
import com.artsync.domain.spacemember.SpaceMemberRepository;
import com.artsync.domain.user.UserRepository;
import com.artsync.dto.SpaceMemberResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 수업 참여자 등록 / 월간 한도 관리 서비스.
 */
@Service
@Transactional(readOnly = true)
public class SpaceMemberService {
    private static final List<ReservationStatus> ACTIVE_RESERVATION_STATUSES =
            List.of(ReservationStatus.REQUESTED, ReservationStatus.CONFIRMED);

    private final SpaceMemberRepository spaceMemberRepository;
    private final SpaceMemberMonthlyLimitRepository monthlyLimitRepository;
    private final ReservationRepository reservationRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final UserRepository userRepository;
    private final SpaceService spaceService;

    public SpaceMemberService(SpaceMemberRepository spaceMemberRepository,
                              SpaceMemberMonthlyLimitRepository monthlyLimitRepository,
                              ReservationRepository reservationRepository,
                              TimeSlotRepository timeSlotRepository,
                              UserRepository userRepository,
                              SpaceService spaceService) {
        this.spaceMemberRepository = spaceMemberRepository;
        this.monthlyLimitRepository = monthlyLimitRepository;
        this.reservationRepository = reservationRepository;
        this.timeSlotRepository = timeSlotRepository;
        this.userRepository = userRepository;
        this.spaceService = spaceService;
    }

    /**
     * 참여자를 수업에 자동 등록.
     * 이미 등록되어 있으면 아무것도 하지 않는다.
     */
    @Transactional
    public SpaceMember getOrCreate(Long spaceId, Long memberId) {
        return spaceMemberRepository.findBySpaceIdAndMemberId(spaceId, memberId)
                .orElseGet(() -> {
                    int defaultLimit = spaceService.getSpace(spaceId).getDefaultMonthlyLimit();
                    SpaceMember member = spaceMemberRepository.save(new SpaceMember(spaceId, memberId, defaultLimit));
                    upsertMonthlyBaseLimit(member, YearMonth.now(), defaultLimit);
                    return member;
                });
    }

    /** 참여자가 수업 코드를 입력해 수업에 등록한다. */
    @Transactional
    public Space joinByCode(Long memberId, String joinCode) {
        Space space = spaceService.getSpaceByJoinCode(joinCode);
        getOrCreate(space.getId(), memberId);
        return space;
    }

    public void requireMember(Long spaceId, Long memberId) {
        if (!spaceMemberRepository.existsBySpaceIdAndMemberId(spaceId, memberId)) {
            throw new BusinessException("수업 코드를 먼저 입력해 주세요.");
        }
    }

    /**
     * 선생님용: 수업에 등록된 전체 참여자 목록 + 이번 달 사용 횟수.
     */
    public List<SpaceMemberResponse> getMemberStats(Long userId, Long spaceId) {
        spaceService.requireOwner(userId, spaceId);

        List<SpaceMember> members = spaceMemberRepository.findBySpaceIdOrderByJoinedAtAsc(spaceId);
        if (members.isEmpty()) return List.of();

        YearMonth currentMonth = YearMonth.now();

        // 이번 달 예약 건수 일괄 조회 (memberId → count 맵)
        List<Object[]> rows = reservationRepository.countMonthlyBySpace(
                spaceId,
                ACTIVE_RESERVATION_STATUSES,
                currentMonth.getYear(), currentMonth.getMonthValue());

        Map<Long, Long> usedMap = new HashMap<>();
        for (Object[] row : rows) {
            usedMap.put((Long) row[0], (Long) row[1]);
        }

        YearMonth nextMonth = currentMonth.plusMonths(1);

        // 참여자 이름 일괄 조회
        List<Long> memberIds = members.stream().map(SpaceMember::getMemberId).toList();
        Map<Long, String> nameMap = new HashMap<>();
        userRepository.findAllById(memberIds)
                .forEach(u -> nameMap.put(u.getId(), u.getName()));

        return members.stream()
                .map(sm -> {
                    int currentBaseLimit = getBaseLimitForMonth(sm, currentMonth);
                    int carryover = calculateCarryover(sm, currentMonth);
                    int nextBaseLimit = getBaseLimitForMonth(sm, nextMonth);
                    int nextCarryover = calculateCarryover(sm, nextMonth);
                    boolean nextPaymentCompleted = isPaymentCompletedForMonth(sm, nextMonth);
                    return new SpaceMemberResponse(
                            sm.getMemberId(),
                            nameMap.getOrDefault(sm.getMemberId(), "알 수 없음"),
                            currentBaseLimit,
                            usedMap.getOrDefault(sm.getMemberId(), 0L),
                            carryover,
                            currentBaseLimit + carryover,
                            nextMonth.getYear(),
                            nextMonth.getMonthValue(),
                            nextBaseLimit,
                            nextCarryover,
                            nextBaseLimit + nextCarryover,
                            nextPaymentCompleted);
                })
                .toList();
    }

    /**
     * 선생님용: 특정 참여자의 월간 한도 수정.
     */
    @Transactional
    public void updateLimit(Long userId, Long spaceId, Long memberId, int monthlyLimit) {
        spaceService.requireOwner(userId, spaceId);
        SpaceMember sm = spaceMemberRepository.findBySpaceIdAndMemberId(spaceId, memberId)
                .orElseThrow(() -> new NotFoundException("해당 수업에 등록된 참여자가 아닙니다."));
        sm.updateMonthlyLimit(monthlyLimit);
        upsertMonthlyBaseLimit(sm, YearMonth.now(), monthlyLimit);
    }

    /**
     * 선생님용: 참여자를 이 수업에서 삭제한다.
     * 이 수업의 예약 내역과 월별 한도 기록도 함께 정리한다.
     */
    @Transactional
    public void removeMember(Long userId, Long spaceId, Long memberId) {
        spaceService.requireOwner(userId, spaceId);
        spaceMemberRepository.findBySpaceIdAndMemberId(spaceId, memberId)
                .orElseThrow(() -> new NotFoundException("해당 수업에 등록된 참여자가 아닙니다."));

        List<Long> affectedSlotIds =
                reservationRepository.findSlotIdsByMemberIdAndSpaceId(memberId, spaceId);

        reservationRepository.deleteByMemberIdAndSpaceId(memberId, spaceId);
        monthlyLimitRepository.deleteBySpaceIdAndMemberId(spaceId, memberId);
        spaceMemberRepository.deleteBySpaceIdAndMemberId(spaceId, memberId);

        refreshSlotStatuses(affectedSlotIds);
    }

    /**
     * 선생님용: 특정 참여자의 다음 달 납부를 완료하고 한도를 충전한다.
     */
    @Transactional
    public boolean completeNextMonthPayment(Long userId, Long spaceId, Long memberId, int amount) {
        return completeMonthlyPayment(userId, spaceId, memberId, YearMonth.now().plusMonths(1), amount);
    }

    /**
     * 선생님용: 특정 참여자의 다음 달 납부완료를 취소하고 충전한 한도를 되돌린다.
     */
    @Transactional
    public boolean cancelNextMonthPayment(Long userId, Long spaceId, Long memberId) {
        return cancelMonthlyPayment(userId, spaceId, memberId, YearMonth.now().plusMonths(1));
    }

    /**
     * 선생님용: 특정 참여자의 지정 월 납부를 완료하고 한도를 충전한다.
     * 이미 완료된 월이면 중복 충전하지 않는다.
     */
    @Transactional
    public boolean completeMonthlyPayment(Long userId, Long spaceId, Long memberId, YearMonth month, int amount) {
        spaceService.requireOwner(userId, spaceId);
        if (amount <= 0) {
            throw new BusinessException("충전할 한도는 1 이상이어야 합니다.");
        }
        if (month.isBefore(YearMonth.now())) {
            throw new BusinessException("지난 달 납부는 완료 처리할 수 없습니다.");
        }

        SpaceMember sm = spaceMemberRepository.findBySpaceIdAndMemberId(spaceId, memberId)
                .orElseThrow(() -> new NotFoundException("해당 수업에 등록된 참여자가 아닙니다."));
        ensureCurrentMonthLimitSeeded(sm);

        SpaceMemberMonthlyLimit limit = getOrCreateMonthlyLimit(sm, month, 0);
        return limit.completePaymentWithLimit(amount);
    }

    /**
     * 선생님용: 특정 참여자의 지정 월 납부완료를 취소하고 충전한 한도를 되돌린다.
     */
    @Transactional
    public boolean cancelMonthlyPayment(Long userId, Long spaceId, Long memberId, YearMonth month) {
        spaceService.requireOwner(userId, spaceId);
        if (month.isBefore(YearMonth.now())) {
            throw new BusinessException("지난 달 납부완료는 취소할 수 없습니다.");
        }

        SpaceMember sm = spaceMemberRepository.findBySpaceIdAndMemberId(spaceId, memberId)
                .orElseThrow(() -> new NotFoundException("해당 수업에 등록된 참여자가 아닙니다."));

        return monthlyLimitRepository
                .findBySpaceIdAndMemberIdAndLimitYearAndLimitMonth(
                        spaceId,
                        memberId,
                        month.getYear(),
                        month.getMonthValue())
                .map(limit -> limit.cancelPayment(sm.getMonthlyLimit()))
                .orElse(false);
    }

    /**
     * 선생님용: 특정 참여자의 다음 달 한도를 수동으로 추가한다.
     */
    @Transactional
    public void addNextMonthLimit(Long userId, Long spaceId, Long memberId, int amount) {
        addMonthlyLimit(userId, spaceId, memberId, YearMonth.now().plusMonths(1), amount);
    }

    /**
     * 선생님용: 특정 참여자의 지정 월 한도를 수동으로 추가한다.
     */
    @Transactional
    public void addMonthlyLimit(Long userId, Long spaceId, Long memberId, YearMonth month, int amount) {
        spaceService.requireOwner(userId, spaceId);
        if (amount <= 0) {
            throw new BusinessException("추가할 한도는 1 이상이어야 합니다.");
        }
        if (month.isBefore(YearMonth.now())) {
            throw new BusinessException("지난 달 한도는 추가할 수 없습니다.");
        }

        SpaceMember sm = spaceMemberRepository.findBySpaceIdAndMemberId(spaceId, memberId)
                .orElseThrow(() -> new NotFoundException("해당 수업에 등록된 참여자가 아닙니다."));
        ensureCurrentMonthLimitSeeded(sm);

        SpaceMemberMonthlyLimit limit = getOrCreateMonthlyLimit(sm, month, 0);
        limit.addLimit(amount);
    }

    /**
     * 참여자용: 이번 달 해당 수업 사용 횟수 조회.
     */
    public long getMonthlyUsed(Long memberId, Long spaceId) {
        return getMonthlyUsed(memberId, spaceId, YearMonth.now());
    }

    /**
     * 참여자용: 지정한 달의 해당 수업 사용 횟수 조회.
     */
    public long getMonthlyUsed(Long memberId, Long spaceId, YearMonth month) {
        return reservationRepository.countMonthlyByMemberAndSpace(
                memberId, spaceId,
                ACTIVE_RESERVATION_STATUSES,
                month.getYear(), month.getMonthValue());
    }

    /**
     * 참여자의 이번 달 충전 한도 반환. SpaceMember 가 없으면 space 기본값 사용.
     */
    public int getMonthlyLimit(Long memberId, Long spaceId) {
        return getMonthlyBaseLimit(memberId, spaceId, YearMonth.now());
    }

    /**
     * 참여자의 지정 월 충전 한도 반환.
     */
    public int getMonthlyBaseLimit(Long memberId, Long spaceId, YearMonth month) {
        return spaceMemberRepository.findBySpaceIdAndMemberId(spaceId, memberId)
                .map(sm -> getBaseLimitForMonth(sm, month))
                .orElseGet(() -> spaceService.getSpace(spaceId).getDefaultMonthlyLimit());
    }

    /** 참여자의 이번 달 실제 신청 가능 횟수. */
    public int getEffectiveMonthlyLimit(Long memberId, Long spaceId) {
        return getEffectiveMonthlyLimit(memberId, spaceId, YearMonth.now());
    }

    /** 참여자의 지정 월 실제 신청 가능 횟수: 충전 한도 + 직전 달 미사용 이월분. */
    public int getEffectiveMonthlyLimit(Long memberId, Long spaceId, YearMonth month) {
        int baseLimit = getMonthlyBaseLimit(memberId, spaceId, month);
        return baseLimit + getCarryover(memberId, spaceId, month);
    }

    /** 직전 달에 남긴 횟수를 이번 달에 더해준다. 이번 달 신규 등록자는 이월 없음. */
    public int getCarryover(Long memberId, Long spaceId) {
        return getCarryover(memberId, spaceId, YearMonth.now());
    }

    /** 지정 월 기준 직전 달 미사용 횟수. */
    public int getCarryover(Long memberId, Long spaceId, YearMonth month) {
        return spaceMemberRepository.findBySpaceIdAndMemberId(spaceId, memberId)
                .map(sm -> calculateCarryover(sm, month))
                .orElse(0);
    }

    private int calculateCarryover(SpaceMember member, YearMonth month) {
        LocalDate monthStart = month.atDay(1);
        if (!member.getJoinedAt().toLocalDate().isBefore(monthStart)) {
            return 0;
        }

        YearMonth previousMonth = month.minusMonths(1);
        long previousUsed = reservationRepository.countMonthlyByMemberAndSpace(
                member.getMemberId(),
                member.getSpaceId(),
                ACTIVE_RESERVATION_STATUSES,
                previousMonth.getYear(),
                previousMonth.getMonthValue());
        int previousBaseLimit = getBaseLimitForMonth(member, previousMonth);
        return Math.max(0, previousBaseLimit - (int) previousUsed);
    }

    private int getBaseLimitForMonth(SpaceMember member, YearMonth month) {
        return monthlyLimitRepository
                .findBySpaceIdAndMemberIdAndLimitYearAndLimitMonth(
                        member.getSpaceId(),
                        member.getMemberId(),
                        month.getYear(),
                        month.getMonthValue())
                .map(SpaceMemberMonthlyLimit::getLimitCount)
                .orElseGet(() -> {
                    if (!monthlyLimitRepository.existsBySpaceIdAndMemberId(
                            member.getSpaceId(),
                            member.getMemberId())) {
                        if (month.isAfter(YearMonth.now())) {
                            return 0;
                        }
                        return member.getMonthlyLimit();
                    }
                    return 0;
                });
    }

    private boolean isPaymentCompletedForMonth(SpaceMember member, YearMonth month) {
        return monthlyLimitRepository
                .findBySpaceIdAndMemberIdAndLimitYearAndLimitMonth(
                        member.getSpaceId(),
                        member.getMemberId(),
                        month.getYear(),
                        month.getMonthValue())
                .map(SpaceMemberMonthlyLimit::isPaymentCompleted)
                .orElse(false);
    }

    private void refreshSlotStatuses(List<Long> slotIds) {
        if (slotIds.isEmpty()) return;
        List<Long> uniqueSlotIds = slotIds.stream().distinct().toList();
        for (TimeSlot slot : timeSlotRepository.findAllById(uniqueSlotIds)) {
            long confirmedCount =
                    reservationRepository.countBySlotIdAndStatus(slot.getId(), ReservationStatus.CONFIRMED);
            if (confirmedCount >= slot.getCapacity()) {
                slot.markFull();
            } else if (slot.getStatus() == SlotStatus.FULL) {
                slot.markAvailable();
            }
        }
    }

    private void ensureCurrentMonthLimitSeeded(SpaceMember member) {
        if (!monthlyLimitRepository.existsBySpaceIdAndMemberId(member.getSpaceId(), member.getMemberId())) {
            upsertMonthlyBaseLimit(member, YearMonth.now(), member.getMonthlyLimit());
        }
    }

    private SpaceMemberMonthlyLimit getOrCreateMonthlyLimit(SpaceMember member, YearMonth month, int initialLimit) {
        return monthlyLimitRepository
                .findBySpaceIdAndMemberIdAndLimitYearAndLimitMonth(
                        member.getSpaceId(),
                        member.getMemberId(),
                        month.getYear(),
                        month.getMonthValue())
                .orElseGet(() -> monthlyLimitRepository.save(new SpaceMemberMonthlyLimit(
                        member.getSpaceId(),
                        member.getMemberId(),
                        month.getYear(),
                        month.getMonthValue(),
                        initialLimit)));
    }

    private SpaceMemberMonthlyLimit upsertMonthlyBaseLimit(SpaceMember member, YearMonth month, int limitCount) {
        SpaceMemberMonthlyLimit limit = getOrCreateMonthlyLimit(member, month, limitCount);
        limit.updateLimit(limitCount);
        return limit;
    }
}
