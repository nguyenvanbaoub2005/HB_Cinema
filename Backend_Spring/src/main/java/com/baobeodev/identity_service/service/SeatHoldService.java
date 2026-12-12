package com.baobeodev.identity_service.service;

import com.baobeodev.identity_service.dto.response.SeatResponse;
import com.baobeodev.identity_service.entity.ScheduleSeat;
import com.baobeodev.identity_service.entity.Seat;
import com.baobeodev.identity_service.exception.AppException;
import com.baobeodev.identity_service.exception.ErrorCode;
import com.baobeodev.identity_service.repository.ScheduleSeatRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Manages temporary per-schedule seat holds (7-minute TTL), per-schedule synchronization locks,
 * and real-time STOMP seat map broadcasts.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SeatHoldService {

  public static final Duration HOLD_DURATION = Duration.ofMinutes(7);
  private static final String TOPIC_SEATS_PREFIX = "/topic/seats/";

  private final ScheduleSeatRepository scheduleSeatRepository;
  private final SimpMessagingTemplate messagingTemplate;

  private final ConcurrentHashMap<Integer, Object> scheduleLocks = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<Integer, ConcurrentHashMap<Integer, SeatHold>> holdsBySchedule =
      new ConcurrentHashMap<>();

  private record SeatHold(String username, Instant expiresAt) {}

  /** Returns the monitor lock dedicated to a specific scheduleId. */
  public Object getScheduleLock(int scheduleId) {
    return scheduleLocks.computeIfAbsent(scheduleId, k -> new Object());
  }

  /**
   * Executes an action while holding synchronized monitors for all given scheduleIds in ascending
   * order to prevent deadlocks across concurrent requests.
   */
  public <T> T executeWithScheduleLocks(List<Integer> scheduleIds, Supplier<T> action) {
    List<Integer> sortedIds =
        scheduleIds == null ? List.of() : scheduleIds.stream().distinct().sorted().toList();
    return acquireAndRun(sortedIds, 0, action);
  }

  private <T> T acquireAndRun(List<Integer> sortedIds, int index, Supplier<T> action) {
    if (index >= sortedIds.size()) {
      return action.get();
    }
    synchronized (getScheduleLock(sortedIds.get(index))) {
      return acquireAndRun(sortedIds, index + 1, action);
    }
  }

  /** Returns true if the seat is currently held and not yet expired. */
  public boolean isHeld(int scheduleId, int seatId) {
    ConcurrentHashMap<Integer, SeatHold> scheduleHolds = holdsBySchedule.get(scheduleId);
    if (scheduleHolds == null) {
      return false;
    }
    SeatHold hold = scheduleHolds.get(seatId);
    if (hold == null) {
      return false;
    }
    if (!hold.expiresAt().isAfter(Instant.now())) {
      scheduleHolds.remove(seatId, hold);
      return false;
    }
    return true;
  }

  /** Returns true if the seat has an active hold belonging to a different user. */
  public boolean isHeldByOther(int scheduleId, int seatId, String username) {
    ConcurrentHashMap<Integer, SeatHold> scheduleHolds = holdsBySchedule.get(scheduleId);
    if (scheduleHolds == null) {
      return false;
    }
    SeatHold hold = scheduleHolds.get(seatId);
    if (hold == null) {
      return false;
    }
    if (!hold.expiresAt().isAfter(Instant.now())) {
      scheduleHolds.remove(seatId, hold);
      return false;
    }
    if (username == null || username.isBlank()) {
      return true;
    }
    return !hold.username().equals(username);
  }

  /**
   * Atomically validates and holds the requested seats for 7 minutes under the schedule lock,
   * then broadcasts the updated seat map via STOMP.
   */
  public void holdSeats(int scheduleId, List<Integer> seatIds, String username) {
    if (seatIds == null || seatIds.isEmpty()) {
      return;
    }
    synchronized (getScheduleLock(scheduleId)) {
      purgeExpiredHolds(scheduleId);

      Map<Integer, ScheduleSeat> seatMap =
          scheduleSeatRepository.findByScheduleId(scheduleId).stream()
              .collect(
                  Collectors.toMap(
                      ss -> ss.getSeat().getId(), Function.identity(), (a, b) -> a));

      for (Integer seatId : seatIds) {
        ScheduleSeat scheduleSeat = seatMap.get(seatId);
        if (scheduleSeat == null) {
          throw new AppException(ErrorCode.INVALID_SEAT_FOR_SCHEDULE);
        }
        if (scheduleSeat.isBooked()) {
          throw new AppException(ErrorCode.SEAT_HAD_ORDERED_BY_OTHER_USER);
        }
        if (isHeldByOther(scheduleId, seatId, username)) {
          throw new AppException(ErrorCode.SEAT_IS_BEING_HELD);
        }
      }

      Instant expiresAt = Instant.now().plus(HOLD_DURATION);
      ConcurrentHashMap<Integer, SeatHold> scheduleHolds =
          holdsBySchedule.computeIfAbsent(scheduleId, k -> new ConcurrentHashMap<>());
      for (Integer seatId : seatIds) {
        scheduleHolds.put(seatId, new SeatHold(username, expiresAt));
      }
      log.info("Held seats {} for schedule {} by user {} until {}", seatIds, scheduleId, username, expiresAt);
      broadcastSeats(scheduleId);
    }
  }

  /** Validates that a seat is not actively held by another user before finalizing booking. */
  public void validateHoldBeforeBooking(int scheduleId, int seatId, String username) {
    synchronized (getScheduleLock(scheduleId)) {
      purgeExpiredHolds(scheduleId);
      if (isHeldByOther(scheduleId, seatId, username)) {
        throw new AppException(ErrorCode.SEAT_IS_BEING_HELD);
      }
    }
  }

  /** Releases holds for the given seats (e.g., after DB commit) and optionally broadcasts. */
  public void releaseSeats(int scheduleId, List<Integer> seatIds, boolean broadcast) {
    if (seatIds == null || seatIds.isEmpty()) {
      return;
    }
    synchronized (getScheduleLock(scheduleId)) {
      ConcurrentHashMap<Integer, SeatHold> scheduleHolds = holdsBySchedule.get(scheduleId);
      if (scheduleHolds != null) {
        for (Integer seatId : seatIds) {
          scheduleHolds.remove(seatId);
        }
        if (scheduleHolds.isEmpty()) {
          holdsBySchedule.remove(scheduleId, scheduleHolds);
        }
      }
      if (broadcast) {
        broadcastSeats(scheduleId);
      }
    }
  }

  /** Releases holds owned by the given user (e.g., when payment fails or is cancelled). */
  public void releaseSeatsForUser(int scheduleId, List<Integer> seatIds, String username) {
    if (seatIds == null || seatIds.isEmpty() || username == null || username.isBlank()) {
      return;
    }
    boolean removedAny = false;
    synchronized (getScheduleLock(scheduleId)) {
      ConcurrentHashMap<Integer, SeatHold> scheduleHolds = holdsBySchedule.get(scheduleId);
      if (scheduleHolds != null) {
        for (Integer seatId : seatIds) {
          SeatHold hold = scheduleHolds.get(seatId);
          if (hold != null && hold.username().equals(username)) {
            scheduleHolds.remove(seatId, hold);
            removedAny = true;
          }
        }
        if (scheduleHolds.isEmpty()) {
          holdsBySchedule.remove(scheduleId, scheduleHolds);
        }
      }
      if (removedAny) {
        log.info("Released holds {} for schedule {} by user {}", seatIds, scheduleId, username);
        broadcastSeats(scheduleId);
      }
    }
  }

  /** Builds the seat list for a schedule, combining DB booked status and active holds. */
  public List<SeatResponse> getSeatResponsesForSchedule(int scheduleId) {
    List<ScheduleSeat> scheduleSeats = scheduleSeatRepository.findByScheduleId(scheduleId);
    return scheduleSeats.stream()
        .map(
            scheduleSeat -> {
              Seat seat = scheduleSeat.getSeat();
              boolean held = !scheduleSeat.isBooked() && isHeld(scheduleId, seat.getId());
              return new SeatResponse(
                  seat.getId(),
                  seat.getName(),
                  scheduleSeat.isBooked() || held,
                  seat.getSeatType(),
                  seat.getPrice(),
                  held);
            })
        .collect(Collectors.toList());
  }

  /** Broadcasts the latest committed + held seat states for a schedule to STOMP subscribers. */
  public void broadcastSeats(int scheduleId) {
    List<SeatResponse> seats = getSeatResponsesForSchedule(scheduleId);
    messagingTemplate.convertAndSend(TOPIC_SEATS_PREFIX + scheduleId, seats);
  }

  /** Periodically cleans up expired 7-minute seat holds and notifies subscribers. */
  @Scheduled(fixedRate = 15000)
  public void releaseExpiredHolds() {
    for (Integer scheduleId : new ArrayList<>(holdsBySchedule.keySet())) {
      boolean expiredRemoved;
      synchronized (getScheduleLock(scheduleId)) {
        expiredRemoved = purgeExpiredHolds(scheduleId);
        if (expiredRemoved) {
          log.info("Expired seat holds released for schedule {}", scheduleId);
          broadcastSeats(scheduleId);
        }
      }
    }
  }

  private boolean purgeExpiredHolds(int scheduleId) {
    ConcurrentHashMap<Integer, SeatHold> scheduleHolds = holdsBySchedule.get(scheduleId);
    if (scheduleHolds == null) {
      return false;
    }
    Instant now = Instant.now();
    boolean removed = false;
    for (Map.Entry<Integer, SeatHold> entry : new ArrayList<>(scheduleHolds.entrySet())) {
      if (!entry.getValue().expiresAt().isAfter(now)) {
        if (scheduleHolds.remove(entry.getKey(), entry.getValue())) {
          removed = true;
        }
      }
    }
    if (scheduleHolds.isEmpty()) {
      holdsBySchedule.remove(scheduleId, scheduleHolds);
    }
    return removed;
  }
}
