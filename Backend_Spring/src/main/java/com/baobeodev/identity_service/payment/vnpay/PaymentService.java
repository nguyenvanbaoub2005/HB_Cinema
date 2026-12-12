package com.baobeodev.identity_service.payment.vnpay;

import com.baobeodev.identity_service.configuration.VNPAYConfig;
import com.baobeodev.identity_service.configuration.VNPayUtil;
import com.baobeodev.identity_service.exception.AppException;
import com.baobeodev.identity_service.exception.ErrorCode;
import com.baobeodev.identity_service.service.SeatHoldService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PaymentService {
  @Autowired private final VNPAYConfig vnPayConfig;
  private final SeatHoldService seatHoldService;

  public PaymentDTO.VNPayResponse createVnPayPayment(HttpServletRequest request) {
    Integer scheduleId = parseScheduleId(request.getParameter("scheduleId"));
    List<Integer> seatIds = parseSeatIds(request.getParameter("seatIds"));
    if (scheduleId != null && !seatIds.isEmpty()) {
      seatHoldService.holdSeats(scheduleId, seatIds, getCurrentUsername());
    }

    long amount = Integer.parseInt(request.getParameter("amount")) * 100L;
    String bankCode = request.getParameter("bankCode");
    Map<String, String> vnpParamsMap = vnPayConfig.getVNPayConfig();
    vnpParamsMap.put("vnp_Amount", String.valueOf(amount));
    if (bankCode != null && !bankCode.isEmpty()) {
      vnpParamsMap.put("vnp_BankCode", bankCode);
    }
    vnpParamsMap.put("vnp_IpAddr", VNPayUtil.getIpAddress(request));
    // build query url
    String queryUrl = VNPayUtil.getPaymentURL(vnpParamsMap, true);
    String hashData = VNPayUtil.getPaymentURL(vnpParamsMap, false);
    String vnpSecureHash = VNPayUtil.hmacSHA512(vnPayConfig.getSecretKey(), hashData);
    queryUrl += "&vnp_SecureHash=" + vnpSecureHash;
    String paymentUrl = vnPayConfig.getVnp_PayUrl() + "?" + queryUrl;
    return PaymentDTO.VNPayResponse.builder()
        .code("ok")
        .message("success")
        .paymentUrl(paymentUrl)
        .build();
  }

  /** Releases held seats belonging to the current user when VNPay callback fails or cancels. */
  public void releaseHeldSeatsFromRequest(HttpServletRequest request) {
    Integer scheduleId = parseScheduleId(request.getParameter("scheduleId"));
    List<Integer> seatIds = parseSeatIds(request.getParameter("seatIds"));
    if (scheduleId != null && !seatIds.isEmpty()) {
      seatHoldService.releaseSeatsForUser(scheduleId, seatIds, getCurrentUsername());
    }
  }

  private Integer parseScheduleId(String scheduleIdParam) {
    if (scheduleIdParam == null || scheduleIdParam.isBlank()) {
      return null;
    }
    try {
      return Integer.parseInt(scheduleIdParam.trim());
    } catch (NumberFormatException e) {
      throw new AppException(ErrorCode.INVALID_KEY);
    }
  }

  private List<Integer> parseSeatIds(String seatIdsParam) {
    if (seatIdsParam == null || seatIdsParam.isBlank()) {
      return List.of();
    }
    try {
      return Arrays.stream(seatIdsParam.split(","))
          .map(String::trim)
          .filter(s -> !s.isEmpty())
          .map(Integer::parseInt)
          .distinct()
          .toList();
    } catch (NumberFormatException e) {
      throw new AppException(ErrorCode.INVALID_KEY);
    }
  }

  private String getCurrentUsername() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    return authentication != null ? authentication.getName() : null;
  }
}
