package com.example.InternetDB_system.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "okx.api")
public class OkxApiConfig {

    private String key = "";
    private String secret = "";
    private String passphrase = "";
    private String baseUrl = "https://www.okx.com";
    private String websocketUrl = "wss://ws.okx.com:8443/ws/v5/public";

    // Getters and Setters
    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key != null ? key : "";
    }

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret != null ? secret : "";
    }

    public String getPassphrase() {
        return passphrase;
    }

    public void setPassphrase(String passphrase) {
        this.passphrase = passphrase != null ? passphrase : "";
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl != null ? baseUrl : "https://www.okx.com";
    }

    public String getWebsocketUrl() {
        return websocketUrl;
    }

    public void setWebsocketUrl(String websocketUrl) {
        this.websocketUrl = websocketUrl != null ? websocketUrl : "wss://ws.okx.com:8443/ws/v5/public";
    }
}