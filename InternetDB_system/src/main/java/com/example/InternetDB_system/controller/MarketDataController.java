package com.example.InternetDB_system.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.example.InternetDB_system.service.OkxApiService;

@RestController
@RequestMapping("/api/market")
public class MarketDataController {

    @Autowired
    private OkxApiService okxService; // OKX REST API 호출 서비스

    // 차트 초기 로딩 시 과거 캔들 데이터 제공
    @GetMapping("/candles")
    public String getInitialCandles(
            @RequestParam String instId,
            @RequestParam String bar,
            @RequestParam(defaultValue = "100") String limit) {
        return okxService.fetchCandles(instId, bar, limit);
    }

}
