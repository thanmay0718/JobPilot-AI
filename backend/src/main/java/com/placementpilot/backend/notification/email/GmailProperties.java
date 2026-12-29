package com.placementpilot.backend.notification.email;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration properties for Gmail API email delivery (Task 1.13).
 * Disabled and dry-run by default so no real emails are ever sent accidentally.
 */
@Component
@ConfigurationProperties(prefix = "app.notifications.gmail")
public class GmailProperties {

    private boolean enabled = false;
    private boolean dryRun = true;
    private boolean verificationEmailEnabled = false;
    private boolean loginEmailEnabled = false;
    private boolean jobAlertEmailEnabled = false;
    private String clientId = "";
    private String clientSecret = "";
    private String refreshToken = "";
    private String senderAddress = "";
    private String senderName = "JobPilot AI";
    private String tokenUrl = "https://oauth2.googleapis.com/token";
    private String sendUrl = "https://gmail.googleapis.com/gmail/v1/users/me/messages/send";
    private long initialDelayMs = 120_000L;
    private long pollIntervalMs = 300_000L;
    private int batchSize = 10;
    private int maxPerRun = 10;
    private int maxRetries = 3;
    private long retryBaseDelaySeconds = 60L;
    private int leaseTimeoutMinutes = 5;
    private int connectTimeoutMs = 3000;
    private int readTimeoutMs = 15000;
    private int maxImmediatePerDay = 2;
    private int maxDigestsPerDay = 1;
    private int maxOpeningsPerDigest = 5;
    private int immediateMinMatchScore = 90;
    private int digestHourLocal = 9;
    private List<String> recipientAllowlist = new ArrayList<>();

    public void validateForLiveMode() {
        List<String> missing = new ArrayList<>();
        if (isBlank(clientId)) missing.add("clientId");
        if (isBlank(clientSecret)) missing.add("clientSecret");
        if (isBlank(refreshToken)) missing.add("refreshToken");
        if (isBlank(senderAddress)) missing.add("senderAddress");
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "Gmail LIVE mode requires configured properties: " + String.join(", ", missing));
        }
    }

    private static boolean isBlank(String v) {
        return v == null || v.isBlank();
    }

    public boolean hasCredentialsConfigured() {
        return !isBlank(clientId) && !isBlank(clientSecret) && !isBlank(refreshToken) && !isBlank(senderAddress);
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isDryRun() { return dryRun; }
    public void setDryRun(boolean dryRun) { this.dryRun = dryRun; }
    public boolean isVerificationEmailEnabled() { return verificationEmailEnabled; }
    public void setVerificationEmailEnabled(boolean verificationEmailEnabled) { this.verificationEmailEnabled = verificationEmailEnabled; }
    public boolean isLoginEmailEnabled() { return loginEmailEnabled; }
    public void setLoginEmailEnabled(boolean loginEmailEnabled) { this.loginEmailEnabled = loginEmailEnabled; }
    public boolean isJobAlertEmailEnabled() { return jobAlertEmailEnabled; }
    public void setJobAlertEmailEnabled(boolean jobAlertEmailEnabled) { this.jobAlertEmailEnabled = jobAlertEmailEnabled; }
    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = clientId; }
    public String getClientSecret() { return clientSecret; }
    public void setClientSecret(String clientSecret) { this.clientSecret = clientSecret; }
    public String getRefreshToken() { return refreshToken; }
    public void setRefreshToken(String refreshToken) { this.refreshToken = refreshToken; }
    public String getSenderAddress() { return senderAddress; }
    public void setSenderAddress(String senderAddress) { this.senderAddress = senderAddress; }
    public String getSenderName() { return senderName; }
    public void setSenderName(String senderName) { this.senderName = senderName; }
    public String getTokenUrl() { return tokenUrl; }
    public void setTokenUrl(String tokenUrl) { this.tokenUrl = tokenUrl; }
    public String getSendUrl() { return sendUrl; }
    public void setSendUrl(String sendUrl) { this.sendUrl = sendUrl; }
    public long getInitialDelayMs() { return initialDelayMs; }
    public void setInitialDelayMs(long initialDelayMs) { this.initialDelayMs = initialDelayMs; }
    public long getPollIntervalMs() { return pollIntervalMs; }
    public void setPollIntervalMs(long pollIntervalMs) { this.pollIntervalMs = pollIntervalMs; }
    public int getBatchSize() { return batchSize; }
    public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
    public int getMaxPerRun() { return maxPerRun; }
    public void setMaxPerRun(int maxPerRun) { this.maxPerRun = maxPerRun; }
    public int getMaxRetries() { return maxRetries; }
    public void setMaxRetries(int maxRetries) { this.maxRetries = maxRetries; }
    public long getRetryBaseDelaySeconds() { return retryBaseDelaySeconds; }
    public void setRetryBaseDelaySeconds(long retryBaseDelaySeconds) { this.retryBaseDelaySeconds = retryBaseDelaySeconds; }
    public int getLeaseTimeoutMinutes() { return leaseTimeoutMinutes; }
    public void setLeaseTimeoutMinutes(int leaseTimeoutMinutes) { this.leaseTimeoutMinutes = leaseTimeoutMinutes; }
    public int getConnectTimeoutMs() { return connectTimeoutMs; }
    public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }
    public int getReadTimeoutMs() { return readTimeoutMs; }
    public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = readTimeoutMs; }
    public int getMaxImmediatePerDay() { return maxImmediatePerDay; }
    public void setMaxImmediatePerDay(int maxImmediatePerDay) { this.maxImmediatePerDay = maxImmediatePerDay; }
    public int getMaxDigestsPerDay() { return maxDigestsPerDay; }
    public void setMaxDigestsPerDay(int maxDigestsPerDay) { this.maxDigestsPerDay = maxDigestsPerDay; }
    public int getMaxOpeningsPerDigest() { return maxOpeningsPerDigest; }
    public void setMaxOpeningsPerDigest(int maxOpeningsPerDigest) { this.maxOpeningsPerDigest = maxOpeningsPerDigest; }
    public int getImmediateMinMatchScore() { return immediateMinMatchScore; }
    public void setImmediateMinMatchScore(int immediateMinMatchScore) { this.immediateMinMatchScore = immediateMinMatchScore; }
    public int getDigestHourLocal() { return digestHourLocal; }
    public void setDigestHourLocal(int digestHourLocal) { this.digestHourLocal = digestHourLocal; }
    public List<String> getRecipientAllowlist() { return recipientAllowlist; }
    public void setRecipientAllowlist(List<String> recipientAllowlist) {
        this.recipientAllowlist = recipientAllowlist == null ? new ArrayList<>() : recipientAllowlist;
    }
}
