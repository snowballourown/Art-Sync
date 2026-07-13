package com.artsync.service;

import com.artsync.domain.reservation.ReservationRepository;
import com.artsync.domain.slot.TimeSlotRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;

@ExtendWith(MockitoExtension.class)
class LessonDataCleanupServiceTest {

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private TimeSlotRepository timeSlotRepository;

    @InjectMocks
    private LessonDataCleanupService lessonDataCleanupService;

    @Test
    @DisplayName("오래된 예약을 먼저 삭제한 뒤 슬롯을 삭제한다")
    void cleanupBefore_deletesReservationsBeforeSlots() {
        LocalDate cutoffDate = LocalDate.of(2026, 5, 10);
        given(reservationRepository.deleteBySlotDateBefore(cutoffDate)).willReturn(7);
        given(timeSlotRepository.deleteBySlotDateBefore(cutoffDate)).willReturn(3);

        LessonDataCleanupService.CleanupResult result =
                lessonDataCleanupService.cleanupBefore(cutoffDate);

        assertThat(result.cutoffDate()).isEqualTo(cutoffDate);
        assertThat(result.deletedReservations()).isEqualTo(7);
        assertThat(result.deletedSlots()).isEqualTo(3);

        InOrder inOrder = inOrder(reservationRepository, timeSlotRepository);
        inOrder.verify(reservationRepository).deleteBySlotDateBefore(cutoffDate);
        inOrder.verify(timeSlotRepository).deleteBySlotDateBefore(cutoffDate);
    }
}
