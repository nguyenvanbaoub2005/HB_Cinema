package com.baobeodev.identity_service.configuration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.datasource.url=jdbc:h2:mem:ws_upgrade_test;MODE=MySQL;NON_KEYWORDS=USER;DB_CLOSE_DELAY=-1",
      "spring.datasource.driver-class-name=org.h2.Driver",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
      "payment.vnPay.secretKey=TEST_VNPAY_SECRET_KEY_1234567890",
      "jwt.signerKey=5z6FgquJbieYiLWnIX+VwsT3LQnEw5G9VFXJ7kqVfhaYbeam0SYWmPl/8EmysqlK84v1"
    })
class WebSocketUpgradeTest {

  @LocalServerPort private int port;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void sockJsRawWebSocketTransport_upgradesWith101() throws Exception {
    WebSocket ws =
        client
            .newWebSocketBuilder()
            .header("Origin", "https://hbcinema.fil.id.vn")
            .buildAsync(
                URI.create("ws://localhost:" + port + "/identity/ws/000/testsession/websocket"),
                new WebSocket.Listener() {})
            .get(10, TimeUnit.SECONDS);
    assertNotNull(ws);
    ws.sendClose(WebSocket.NORMAL_CLOSURE, "done").get(5, TimeUnit.SECONDS);
  }

  @Test
  void nativeEndpoint_upgradesWith101() throws Exception {
    WebSocket ws =
        client
            .newWebSocketBuilder()
            .header("Origin", "https://hbcinema.fil.id.vn")
            .buildAsync(
                URI.create("ws://localhost:" + port + "/identity/ws-native"),
                new WebSocket.Listener() {})
            .get(10, TimeUnit.SECONDS);
    assertNotNull(ws);
    ws.sendClose(WebSocket.NORMAL_CLOSURE, "done").get(5, TimeUnit.SECONDS);
  }

  @Test
  void sockJsBasePath_returnsGreeting200_notAnUpgrade() throws Exception {
    HttpResponse<String> res =
        client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/identity/ws"))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertEquals(200, res.statusCode());
    assertEquals("Welcome to SockJS!\n", res.body());
  }
}
