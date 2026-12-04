package com.tuctuc.auth;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("tuctuc.security")
public class AuthSecurityProperties {
    private String jwtSecret;
    private String issuer = "tuctuc-manager";
    private String audience = "tuctuc-manager-web";
    private Duration accessTtl = Duration.ofMinutes(10);
    private Duration refreshTtl = Duration.ofDays(7);
    private boolean cookieSecure = true;
    private List<String> allowedOrigins = List.of();
    private int loginMaxAttempts = 5;
    private int loginIpMaxAttempts = 100;
    private Duration loginWindow = Duration.ofMinutes(15);

    public String getJwtSecret() { return jwtSecret; }
    public void setJwtSecret(String value) { jwtSecret = value; }
    public String getIssuer() { return issuer; }
    public void setIssuer(String value) { issuer = value; }
    public String getAudience() { return audience; }
    public void setAudience(String value) { audience = value; }
    public Duration getAccessTtl() { return accessTtl; }
    public void setAccessTtl(Duration value) { accessTtl = value; }
    public Duration getRefreshTtl() { return refreshTtl; }
    public void setRefreshTtl(Duration value) { refreshTtl = value; }
    public boolean isCookieSecure() { return cookieSecure; }
    public void setCookieSecure(boolean value) { cookieSecure = value; }
    public List<String> getAllowedOrigins() { return allowedOrigins; }
    public void setAllowedOrigins(List<String> value) { allowedOrigins = value; }
    public int getLoginMaxAttempts() { return loginMaxAttempts; }
    public void setLoginMaxAttempts(int value) { loginMaxAttempts = value; }
    public int getLoginIpMaxAttempts() { return loginIpMaxAttempts; }
    public void setLoginIpMaxAttempts(int value) { loginIpMaxAttempts = value; }
    public Duration getLoginWindow() { return loginWindow; }
    public void setLoginWindow(Duration value) { loginWindow = value; }
}
