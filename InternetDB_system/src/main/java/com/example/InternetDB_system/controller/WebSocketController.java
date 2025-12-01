package com.example.InternetDB_system.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;
import com.example.InternetDB_system.websocket.OkxWebSocketHandler;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Controller
public class WebSocketController {

    @Autowired
    private SimpMessagingTemplate template;

    @Autowired
    private OkxWebSocketHandler okxWebSocketHandler;

    private final ObjectMapper objectMapper = new ObjectMapper();

    // 티커 데이터 구독 요청 처리
    @MessageMapping("/subscribe-ticker")
    public void subscribeTicker(@Payload String message) {
        try {
            JsonNode jsonNode = objectMapper.readTree(message);
            String instId = jsonNode.get("instId").asText();
            String action = jsonNode.get("action").asText();

            System.out.println("티커 구독 요청: " + instId + " - " + action);

            if ("subscribe".equals(action)) {
                // OKX WebSocket에 티커 구독 요청
                okxWebSocketHandler.subscribeToTicker(instId);

                // 클라이언트에게 구독 확인 응답
                template.convertAndSend("/topic/ticker/" + instId,
                        "{\"status\":\"subscribed\",\"instId\":\"" + instId + "\"}");
            }
        } catch (Exception e) {
            System.err.println("티커 구독 요청 처리 오류: " + e.getMessage());
            e.printStackTrace();
        }
    }

    // 캔들 데이터 구독 요청 처리
    @MessageMapping("/subscribe-candles")
    public void subscribeCandles(@Payload String message) {
        try {
            JsonNode jsonNode = objectMapper.readTree(message);
            String instId = jsonNode.get("instId").asText();
            String bar = jsonNode.get("bar").asText();
            String action = jsonNode.get("action").asText();

            System.out.println("캔들 구독 요청: " + instId + " - " + bar + " - " + action);

            if ("subscribe".equals(action)) {
                // OKX WebSocket에 캔들 구독 요청
                okxWebSocketHandler.subscribeToCandles(instId, bar);

                // 클라이언트에게 구독 확인 응답
                template.convertAndSend("/topic/candles/" + instId + "/" + bar,
                        "{\"status\":\"subscribed\",\"instId\":\"" + instId + "\",\"bar\":\"" + bar + "\"}");
            }
        } catch (Exception e) {
            System.err.println("캔들 구독 요청 처리 오류: " + e.getMessage());
            e.printStackTrace();
        }
    }

    // 티커 구독 해제 요청 처리
    @MessageMapping("/unsubscribe-ticker")
    public void unsubscribeTicker(@Payload String message) {
        try {
            JsonNode jsonNode = objectMapper.readTree(message);
            String instId = jsonNode.get("instId").asText();
            String action = jsonNode.get("action").asText();

            System.out.println("티커 구독 해제 요청: " + instId + " - " + action);

            if ("unsubscribe".equals(action)) {
                // OKX WebSocket에 티커 구독 해제 요청
                okxWebSocketHandler.unsubscribeFromTicker(instId);
            }
        } catch (Exception e) {
            System.err.println("티커 구독 해제 요청 처리 오류: " + e.getMessage());
            e.printStackTrace();
        }
    }

    // 캔들 구독 해제 요청 처리
    @MessageMapping("/unsubscribe-candles")
    public void unsubscribeCandles(@Payload String message) {
        try {
            JsonNode jsonNode = objectMapper.readTree(message);
            String instId = jsonNode.get("instId").asText();
            String bar = jsonNode.get("bar").asText();
            String action = jsonNode.get("action").asText();

            System.out.println("캔들 구독 해제 요청: " + instId + " - " + bar + " - " + action);

            if ("unsubscribe".equals(action)) {
                // OKX WebSocket에 캔들 구독 해제 요청
                okxWebSocketHandler.unsubscribeFromCandles(instId, bar);
            }
        } catch (Exception e) {
            System.err.println("캔들 구독 해제 요청 처리 오류: " + e.getMessage());
            e.printStackTrace();
        }
    }
}