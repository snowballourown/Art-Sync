package com.artsync.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.kakao-unlink")
public record KakaoUnlinkProperties(@DefaultValue("false") boolean enabled,
                                     @DefaultValue("") String appId,
                                     @DefaultValue("") String adminKey) {
    public KakaoUnlinkProperties {
        if (enabled && (appId == null || !appId.matches("[1-9][0-9]{0,19}")
                || adminKey == null || adminKey.isBlank() || !adminKey.equals(adminKey.trim()))) {
            throw new IllegalArgumentException("Kakao unlink requires a valid app ID and primary admin key.");
        }
    }

    @Override
    public String toString() {
        return "KakaoUnlinkProperties[enabled=" + enabled + ", appId=" + appId + ", adminKey=[REDACTED]]";
    }
}
