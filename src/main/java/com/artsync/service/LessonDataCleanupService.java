package com.artsync.service;

import com.artsync.domain.reservation.ReservationRepository;
import com.artsync.domain.slot.TimeSlotRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * 오래된 수강 기록을 자동 정리한다.
 * 기준: 수업 날짜가 오늘로부터 2개월보다 이전인 슬롯과 연결 예약.
 */
@Service
@Transactional
public class LessonDataCleanupService {

    private static final Logger log = LoggerFactory.getLogger(LessonDataCleanupService.class);
    private static final int RETENTION_MONTHS = 2;

    private final ReservationRepository reservationRepository;
    private final TimeSlotRepository timeSlotRepository;

    public LessonDataCleanupService(ReservationRepository reservationRepository,
                                    TimeSlotRepository timeSlotRepository) {
        this.reservationRepository = reservationRepository;
        this.timeSlotRepository = timeSlotRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void cleanupOnStartup() {
        cleanupOldLessonData();
    }

    @Scheduled(cron = "0 20 3 * * *", zone = "Asia/Seoul")
    public void cleanupOldLessonData() {
        LocalDate cutoffDate = LocalDate.now().minusMonths(RETENTION_MONTHS);
        CleanupResult result = cleanupBefore(cutoffDate);
        if (result.deletedReservations() > 0 || result.deletedSlots() > 0) {
            log.info("Old lesson data cleanup completed. cutoffDate={}, reservations={}, slots={}",
                    result.cutoffDate(), result.deletedReservations(), result.deletedSlots());
        }
    }

    public CleanupResult cleanupBefore(LocalDate cutoffDate) {
        int deletedReservations = reservationRepository.deleteBySlotDateBefore(cutoffDate);
        int deletedSlots = timeSlotRepository.deleteBySlotDateBefore(cutoffDate);
        return new CleanupResult(cutoffDate, deletedReservations, deletedSlots);
    }

    public record CleanupResult(LocalDate cutoffDate, int deletedReservations, int deletedSlots) {
    }
}
