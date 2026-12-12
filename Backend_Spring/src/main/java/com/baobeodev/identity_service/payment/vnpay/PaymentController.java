package com.baobeodev.identity_service.payment.vnpay;

import com.baobeodev.identity_service.dto.response.ResponseObject;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/payment")
@RequiredArgsConstructor
public class PaymentController {
  private final PaymentService paymentService;

  @GetMapping("/vn-pay")
  public ResponseObject<PaymentDTO.VNPayResponse> pay(HttpServletRequest request) {
    return new ResponseObject<>(
        HttpStatus.OK, "Success", paymentService.createVnPayPayment(request));
  }

  @GetMapping("/vn-pay-callback")
  public ResponseObject<PaymentDTO.VNPayResponse> payCallbackHandler(HttpServletRequest request) {
    String status = request.getParameter("vnp_ResponseCode");
    if ("00".equals(status)) {
      return new ResponseObject<>(
          HttpStatus.OK, "Success", new PaymentDTO.VNPayResponse("00", "Success", ""));
    } else {
      paymentService.releaseHeldSeatsFromRequest(request);
      return new ResponseObject<>(HttpStatus.BAD_REQUEST, "Failed", null);
    }
  }
}
