package com.placementpilot.backend.notification.email;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Independent feature flag and configuration for successful-login security emails.
 * Disabled by default so development/test runs never send unexpected emails.
 */
@Component
@ConfigurationProperties(prefix = "app.notifications.login-email")
public class LoginSecurityEmailProperties {

    private boolean enabled = false;
    private String securitySettingsUrl = "";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getSecuritySettingsUrl() {
        return securitySettingsUrl;
    }

    public void setSecuritySettingsUrl(String securitySettingsUrl) {
        this.securitySettingsUrl = securitySettingsUrl == null ? "" : securitySettingsUrl.trim();
    }
}
