package com.baobeodev.identity_service.controller;

import com.baobeodev.identity_service.dto.request.ApiResponse;
import com.baobeodev.identity_service.dto.request.TicketRequest;
import com.baobeodev.identity_service.dto.request.TicketRequestWrapper;
import com.baobeodev.identity_service.dto.response.TicketAggregateResponse;
import com.baobeodev.identity_service.dto.response.TicketResponse;
import com.baobeodev.identity_service.entity.Combo;
import com.baobeodev.identity_service.service.SeatHoldService;
import com.baobeodev.identity_service.service.TicketService;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/tickets")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class TicketController {
  TicketService ticketService;
  SeatHoldService seatHoldService;

  @GetMapping
  public ApiResponse<List<TicketResponse>> getAllTickets() {
    return ApiResponse.<List<TicketResponse>>builder()
        .result(ticketService.getAllTickets())
        .build();
  }

  @PostMapping
  public ApiResponse<TicketAggregateResponse> createTickets(
      @RequestParam(required = false) Integer billId,
      @RequestBody TicketRequestWrapper requestWrapper) {
    List<TicketRequest> ticketRequests = requestWrapper.getTicketRequests();
    List<Combo> combos = requestWrapper.getCombos();
    List<Integer> scheduleIds =
        ticketRequests == null
            ? List.of()
            : ticketRequests.stream().map(TicketRequest::getScheduleId).distinct().toList();

    TicketAggregateResponse ticketAggregateResponse =
        seatHoldService.executeWithScheduleLocks(
            scheduleIds,
            () -> {
              TicketAggregateResponse response =
                  ticketService.createTickets(billId, ticketRequests, combos);
              // Transaction has already committed; clear holds and broadcast committed seat states.
              if (ticketRequests != null && !ticketRequests.isEmpty()) {
                Map<Integer, List<Integer>> seatsBySchedule =
                    ticketRequests.stream()
                        .collect(
                            Collectors.groupingBy(
                                TicketRequest::getScheduleId,
                                Collectors.mapping(
                                    TicketRequest::getSeatId, Collectors.toList())));
                seatsBySchedule.forEach(
                    (scheduleId, seatIds) ->
                        seatHoldService.releaseSeats(scheduleId, seatIds, true));
              }
              return response;
            });
    return ApiResponse.<TicketAggregateResponse>builder().result(ticketAggregateResponse).build();
  }

  @GetMapping("/bill/{billId}")
  public ApiResponse<List<TicketResponse>> getTicketsByBillId(@PathVariable Integer billId) {
    List<TicketResponse> ticketResponses = ticketService.getTicketsByBillId(billId);
    return ApiResponse.<List<TicketResponse>>builder().result(ticketResponses).build();
  }
}
