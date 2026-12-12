package com.baobeodev.identity_service.service;

import com.baobeodev.identity_service.dto.request.SeatRequest;
import com.baobeodev.identity_service.dto.response.SeatResponse;
import com.baobeodev.identity_service.entity.Seat;
import com.baobeodev.identity_service.exception.AppException;
import com.baobeodev.identity_service.exception.ErrorCode;
import com.baobeodev.identity_service.repository.SeatRepository;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Slf4j // cho ghi log
public class SeatService {
  SeatRepository seatRepository;
  SeatHoldService seatHoldService;

  public List<SeatResponse> getSeatsForSchedule(int scheduleId) {
    return seatHoldService.getSeatResponsesForSchedule(scheduleId);
  }

  @PreAuthorize("hasRole('ADMIN')")
  public SeatResponse updateSeat(SeatRequest seatRequest, int seatId) {
    Seat seat =
        seatRepository.findById(seatId).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));

    seat.setName(seatRequest.getName());
    seat.setSeatType(seatRequest.getSeatType());
    seat.setPrice(seatRequest.getPrice());
    Seat updatedSeat = seatRepository.save(seat);

    return new SeatResponse(
        updatedSeat.getId(),
        updatedSeat.getName(),
        updatedSeat == null,
        updatedSeat.getSeatType(),
        updatedSeat.getPrice(),
        false);
  }
}
