package com.baobeodev.identity_service.configuration;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:ws_test;MODE=MySQL;NON_KEYWORDS=USER;DB_CLOSE_DELAY=-1",
      "spring.datasource.driver-class-name=org.h2.Driver",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
      "payment.vnPay.secretKey=TEST_VNPAY_SECRET_KEY_1234567890",
      "jwt.signerKey=5z6FgquJbieYiLWnIX+VwsT3LQnEw5G9VFXJ7kqVfhaYbeam0SYWmPl/8EmysqlK84v1"
    })
@AutoConfigureMockMvc
class WebSocketHandshakeTest {

  @Autowired private MockMvc mockMvc;

  @Test
  void protectedEndpointWithoutToken_returns401JsonInsteadOfBlank200() throws Exception {
    mockMvc
        .perform(get("/nonexistent-protected-path"))
        .andExpect(status().isUnauthorized())
        .andExpect(content().string(containsString("\"code\":")));
  }

  @Test
  void sockJsInfoEndpoint_isPermittedAndReturnsSockJsPayloadWithoutDuplicateCors()
      throws Exception {
    MvcResult result =
        mockMvc
            .perform(get("/ws/info").header("Origin", "https://hbcinema.fil.id.vn"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("\"websocket\":true")))
            .andReturn();

    // Ensure Access-Control-Allow-Origin is not duplicated when CorsFilter + SockJS both run
    assertEquals(1, result.getResponse().getHeaders("Access-Control-Allow-Origin").size());
  }
}
