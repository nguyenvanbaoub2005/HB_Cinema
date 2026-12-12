package com.baobeodev.identity_service.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.baobeodev.identity_service.entity.ScheduleSeat;
import com.baobeodev.identity_service.entity.Seat;
import com.baobeodev.identity_service.exception.AppException;
import com.baobeodev.identity_service.exception.ErrorCode;
import com.baobeodev.identity_service.repository.ScheduleSeatRepository;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

@ExtendWith(MockitoExtension.class)
class SeatHoldServiceTest {

  @Mock private ScheduleSeatRepository scheduleSeatRepository;
  @Mock private SimpMessagingTemplate messagingTemplate;

  @InjectMocks private SeatHoldService seatHoldService;

  private ScheduleSeat seat1;
  private ScheduleSeat seat2;

  @BeforeEach
  void setUp() {
    seat1 =
        ScheduleSeat.builder()
            .id(101)
            .seat(Seat.builder().id(1).name("A1").seatType("Standard").price(10).build())
            .booked(false)
            .build();
    seat2 =
        ScheduleSeat.builder()
            .id(102)
            .seat(Seat.builder().id(2).name("A2").seatType("Standard").price(10).build())
            .booked(false)
            .build();
  }

  @Test
  void holdSeats_marksSeatsUnavailableAndBroadcasts() {
    when(scheduleSeatRepository.findByScheduleId(1)).thenReturn(List.of(seat1, seat2));

    seatHoldService.holdSeats(1, List.of(1), "alice");

    assertTrue(seatHoldService.isHeld(1, 1));
    assertFalse(seatHoldService.isHeld(1, 2));
    assertTrue(seatHoldService.isHeldByOther(1, 1, "bob"));
    assertFalse(seatHoldService.isHeldByOther(1, 1, "alice"));

    var seats = seatHoldService.getSeatResponsesForSchedule(1);
    assertTrue(seats.stream().filter(s -> s.getId() == 1).findFirst().orElseThrow().isBooked());
    assertFalse(seats.stream().filter(s -> s.getId() == 2).findFirst().orElseThrow().isBooked());
    assertTrue(seats.stream().filter(s -> s.getId() == 1).findFirst().orElseThrow().isHeld());
    assertFalse(seats.stream().filter(s -> s.getId() == 2).findFirst().orElseThrow().isHeld());

    verify(messagingTemplate).convertAndSend(eq("/topic/seats/1"), anyList());
  }

  @Test
  void holdSeats_concurrentRequestsSameSeat_onlyOneSucceeds() throws InterruptedException {
    when(scheduleSeatRepository.findByScheduleId(1)).thenReturn(List.of(seat1));

    int threads = 8;
    ExecutorService executor = Executors.newFixedThreadPool(threads);
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch doneLatch = new CountDownLatch(threads);
    AtomicInteger successCount = new AtomicInteger();
    AtomicInteger heldErrorCount = new AtomicInteger();

    for (int i = 0; i < threads; i++) {
      final String user = "user-" + i;
      executor.submit(
          () -> {
            try {
              startLatch.await();
              seatHoldService.holdSeats(1, List.of(1), user);
              successCount.incrementAndGet();
            } catch (AppException ex) {
              if (ex.getErrorCode() == ErrorCode.SEAT_IS_BEING_HELD) {
                heldErrorCount.incrementAndGet();
              }
            } catch (InterruptedException ignored) {
              Thread.currentThread().interrupt();
            } finally {
              doneLatch.countDown();
            }
          });
    }

    startLatch.countDown();
    doneLatch.await();
    executor.shutdown();

    assertEquals(1, successCount.get());
    assertEquals(threads - 1, heldErrorCount.get());
  }

  @Test
  void releaseSeatsForUser_onlyReleasesOwnHold() {
    when(scheduleSeatRepository.findByScheduleId(1)).thenReturn(List.of(seat1));

    seatHoldService.holdSeats(1, List.of(1), "alice");
    seatHoldService.releaseSeatsForUser(1, List.of(1), "bob");
    assertTrue(seatHoldService.isHeld(1, 1));

    seatHoldService.releaseSeatsForUser(1, List.of(1), "alice");
    assertFalse(seatHoldService.isHeld(1, 1));
    verify(messagingTemplate, times(2)).convertAndSend(eq("/topic/seats/1"), anyList());
  }

  @Test
  void validateHoldBeforeBooking_throwsForOtherUserButAllowsHolder() {
    when(scheduleSeatRepository.findByScheduleId(1)).thenReturn(List.of(seat1));

    seatHoldService.holdSeats(1, List.of(1), "alice");

    assertDoesNotThrow(() -> seatHoldService.validateHoldBeforeBooking(1, 1, "alice"));
    AppException ex =
        assertThrows(
            AppException.class, () -> seatHoldService.validateHoldBeforeBooking(1, 1, "bob"));
    assertEquals(ErrorCode.SEAT_IS_BEING_HELD, ex.getErrorCode());
  }
}
