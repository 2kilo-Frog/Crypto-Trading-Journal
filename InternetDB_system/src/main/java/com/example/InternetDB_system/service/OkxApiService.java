package com.example.InternetDB_system.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import com.example.InternetDB_system.config.OkxApiConfig;

@Service
public class OkxApiService {

    @Autowired
    private OkxApiConfig okxConfig;

    private final RestTemplate restTemplate = new RestTemplate();

    public String fetchCandles(String instId, String bar) {
        return fetchCandles(instId, bar, "100"); // 기본값 100
    }

    public String fetchCandles(String instId, String bar, String limit) {
        String url = String.format("%s/api/v5/market/candles?instId=%s&bar=%s&limit=%s",
                okxConfig.getBaseUrl(), instId, bar, limit);
        try {
            System.out.println("OKX API 호출: " + url);
            return restTemplate.getForObject(url, String.class);
        } catch (Exception e) {
            System.err.println("캔들 데이터 가져오기 실패: " + e.getMessage());
            return "{\"error\": \"Failed to fetch candle data\"}";
        }
    }

}