package com.example.InternetDB_system.websocket;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import com.example.InternetDB_system.config.OkxApiConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletionStage;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class OkxWebSocketHandler implements WebSocket.Listener {

    @Autowired
    private SimpMessagingTemplate template;

    @Autowired
    private OkxApiConfig okxConfig;

    private WebSocket webSocket;
    private HttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    // 구독 중인 티커와 캔들 추적
    private final Set<String> subscribedTickers = ConcurrentHashMap.newKeySet();
    private final Set<String> subscribedCandles = ConcurrentHashMap.newKeySet();

    // Heartbeat 및 재연결 로직 관련
    private ScheduledExecutorService scheduler;
    private final AtomicBoolean isConnecting = new AtomicBoolean(false);

    @PostConstruct
    public void init() {
        System.out.println("OKX WebSocket Handler 초기화됨");
        System.out.println("WebSocket URL: " + okxConfig.getWebsocketUrl());

        // HTTP 클라이언트 초기화
        httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();

        // WebSocket 연결 시작
        connectToOkx();
    }

    private void connectToOkx() {
        if (isConnecting.get() || (webSocket != null && !webSocket.isInputClosed())) {
            System.out.println("이미 연결 중이거나 연결된 상태입니다.");
            return;
        }

        isConnecting.set(true);

        try {
            URI uri = URI.create(okxConfig.getWebsocketUrl());

            System.out.println("OKX WebSocket에 연결을 시도합니다...");
            httpClient.newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .buildAsync(uri, this);

        } catch (Exception e) {
            System.err.println("OKX WebSocket 연결 시도 실패: " + e.getMessage());
            isConnecting.set(false);
            scheduleReconnect();
        }
    }

    // 티커 데이터 구독
    public void subscribeToTicker(String instId) {
        if (webSocket == null || webSocket.isInputClosed()) {
            System.err.println("WebSocket이 연결되어 있지 않아 티커 구독을 할 수 없습니다: " + instId);
            return;
        }
        if (subscribedTickers.contains(instId)) {
            System.out.println("이미 구독 중인 티커입니다: " + instId);
            return;
        }

        String subscribeMessage = String.format("""
                {
                    "op": "subscribe",
                    "args": [
                        {
                            "channel": "tickers",
                            "instId": "%s"
                        }
                    ]
                }
                """, instId);

        webSocket.sendText(subscribeMessage, true);
        subscribedTickers.add(instId);
        System.out.println("티커 구독 메시지 전송: " + instId);
    }

    // 캔들 데이터 구독
    public void subscribeToCandles(String instId, String bar) {
        String key = instId + ":" + bar;
        if (webSocket == null || webSocket.isInputClosed()) {
            System.err.println("WebSocket이 연결되어 있지 않아 캔들 구독을 할 수 없습니다: " + key);
            return;
        }
        if (subscribedCandles.contains(key)) {
            System.out.println("이미 구독 중인 캔들입니다: " + key);
            return;
        }

        String subscribeMessage = String.format("""
                {
                    "op": "subscribe",
                    "args": [
                        {
                            "channel": "candle%s",
                            "instId": "%s"
                        }
                    ]
                }
                """, bar, instId);

        webSocket.sendText(subscribeMessage, true);
        subscribedCandles.add(key);
        System.out.println("캔들 구독 메시지 전송: " + instId + " - " + bar);
    }

    // 티커 구독 해제
    public void unsubscribeFromTicker(String instId) {
        if (webSocket == null || !subscribedTickers.contains(instId)) {
            return;
        }

        String unsubscribeMessage = String.format("""
                {
                    "op": "unsubscribe",
                    "args": [
                        {
                            "channel": "tickers",
                            "instId": "%s"
                        }
                    ]
                }
                """, instId);

        webSocket.sendText(unsubscribeMessage, true);
        subscribedTickers.remove(instId);
        System.out.println("티커 구독 해제 메시지 전송: " + instId);
    }

    // 캔들 구독 해제
    public void unsubscribeFromCandles(String instId, String bar) {
        String key = instId + ":" + bar;
        if (webSocket == null || !subscribedCandles.contains(key)) {
            return;
        }

        String unsubscribeMessage = String.format("""
                {
                    "op": "unsubscribe",
                    "args": [
                        {
                            "channel": "candle%s",
                            "instId": "%s"
                        }
                    ]
                }
                """, bar, instId);

        webSocket.sendText(unsubscribeMessage, true);
        subscribedCandles.remove(key);
        System.out.println("캔들 구독 해제 메시지 전송: " + instId + " - " + bar);
    }

    @Override
    public void onOpen(WebSocket openedWebSocket) {
        System.out.println("OKX WebSocket 연결 성공 (onOpen)");
        this.webSocket = openedWebSocket;
        isConnecting.set(false);
        WebSocket.Listener.super.onOpen(openedWebSocket);

        // 연결 성공 후 heartbeat 시작 및 구독 복원
        startHeartbeat();
        restoreSubscriptions();
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        String message = data.toString();

        try {
            // Pong 메시지 처리
            if (message.equals("pong")) {
                System.out.println("Pong 수신. 연결 활성 상태.");
                return WebSocket.Listener.super.onText(webSocket, data, last);
            }

            JsonNode jsonNode = objectMapper.readTree(message);

            // 티커 데이터 처리
            if (message.contains("\"channel\":\"tickers\"")) {
                handleTickerData(jsonNode);
            }
            // 캔들 데이터 처리
            else if (message.contains("\"channel\":\"candle")) {
                handleCandleData(jsonNode);
            }
            // 구독 확인 메시지
            else if (jsonNode.has("event") && "subscribe".equals(jsonNode.get("event").asText())) {
                System.out.println("구독 확인: " + jsonNode.get("arg").get("channel").asText() + " for "
                        + jsonNode.get("arg").get("instId").asText());
            }
            // 로그인 또는 오류 이벤트
            else if (jsonNode.has("event")) {
                System.out.println("이벤트 메시지 수신: " + message);
            }
            // 기타 메시지
            else {
                System.out.println("OKX에서 받은 기타 메시지: " + message);
            }
        } catch (Exception e) {
            System.err.println("메시지 처리 오류: " + e.getMessage() + " | 메시지: " + message);
            e.printStackTrace();
        }

        return WebSocket.Listener.super.onText(webSocket, data, last);
    }

    // 티커 데이터 처리 및 전송
    private void handleTickerData(JsonNode jsonNode) {
        try {
            if (jsonNode.has("data") && jsonNode.get("data").isArray()) {
                JsonNode dataArray = jsonNode.get("data");
                for (JsonNode tickerData : dataArray) {
                    if (tickerData.has("instId")) {
                        String instId = tickerData.get("instId").asText();

                        // 종목별 토픽으로 전송
                        template.convertAndSend("/topic/ticker/" + instId, jsonNode.toString());
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("티커 데이터 처리 오류: " + e.getMessage());
            e.printStackTrace();
        }
    }

    // 캔들 데이터 처리 및 전송
    private void handleCandleData(JsonNode jsonNode) {
        try {
            if (jsonNode.has("arg") && jsonNode.has("data")) {
                JsonNode argNode = jsonNode.get("arg");
                String channel = argNode.get("channel").asText();
                String instId = argNode.get("instId").asText();

                // 채널에서 시간봉 정보 추출
                String timeframe = channel.replace("candle", "");

                // 종목별, 시간봉별 토픽으로 전송
                template.convertAndSend("/topic/candles/" + instId + "/" + timeframe, jsonNode.toString());
            }
        } catch (Exception e) {
            System.err.println("캔들 데이터 처리 오류: " + e.getMessage());
            e.printStackTrace();
        }
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        System.err.println("WebSocket 오류 발생: " + error.getMessage());
        error.printStackTrace();
        isConnecting.set(false);
        stopHeartbeat();
        scheduleReconnect();
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        System.out.println("WebSocket 연결 종료: " + statusCode + " - " + reason);
        isConnecting.set(false);
        stopHeartbeat();
        scheduleReconnect();
        return WebSocket.Listener.super.onClose(webSocket, statusCode, reason);
    }

    private void scheduleReconnect() {
        if (isConnecting.get())
            return;

        System.out.println("5초 후 재연결을 시도합니다...");
        // 스케줄러가 종료되었을 수 있으니 새로 생성
        if (scheduler == null || scheduler.isShutdown()) {
            scheduler = Executors.newSingleThreadScheduledExecutor();
        }
        scheduler.schedule(this::connectToOkx, 5, TimeUnit.SECONDS);
    }

    private void restoreSubscriptions() {
        if (webSocket == null || webSocket.isInputClosed())
            return;

        System.out.println("구독 복원을 시작합니다...");

        // 기존 구독 목록 복사하여 동시성 문제 방지
        Set<String> tickersToRestore = Set.copyOf(subscribedTickers);
        Set<String> candlesToRestore = Set.copyOf(subscribedCandles);

        // 복원 전 현재 구독 목록 초기화
        subscribedTickers.clear();
        subscribedCandles.clear();

        tickersToRestore.forEach(this::subscribeToTicker);
        candlesToRestore.forEach(key -> {
            String[] parts = key.split(":");
            if (parts.length == 2) {
                subscribeToCandles(parts[0], parts[1]);
            }
        });

        System.out.println("구독 복원 완료");
    }

    private void startHeartbeat() {
        stopHeartbeat(); // 기존 하트빗 중지
        scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleAtFixedRate(() -> {
            try {
                if (webSocket != null && !webSocket.isInputClosed()) {
                    System.out.println("Ping 전송...");
                    webSocket.sendText("ping", true);
                }
            } catch (Exception e) {
                System.err.println("Ping 전송 실패: " + e.getMessage());
            }
        }, 0, 20, TimeUnit.SECONDS); // 20초마다 Ping 전송
    }

    private void stopHeartbeat() {
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.shutdown();
            System.out.println("Heartbeat 스케줄러 중지됨");
        }
    }

    @PreDestroy
    public void cleanup() {
        stopHeartbeat();
        if (webSocket != null && !webSocket.isInputClosed()) {
            webSocket.sendClose(WebSocket.NORMAL_CLOSURE, "Application is shutting down");
        }
        System.out.println("OKX WebSocket Handler 정리됨");
    }
}