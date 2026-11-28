package com.artsync.security;

import com.artsync.config.KakaoUnlinkProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;

class KakaoUnlinkConfigurationTest {
    @Test
    void disabledWebhookDoesNotRequireAnAdminKey() {
        assertThatCode(() -> new KakaoUnlinkProperties(false, "", "")).doesNotThrowAnyException();
    }

    @Test
    void enabledWebhookRejectsMissingCredentialsAndInvalidAppIds() {
        assertThatThrownBy(() -> new KakaoUnlinkProperties(true, "", "key"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new KakaoUnlinkProperties(true, "12345", ""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new KakaoUnlinkProperties(true, "not-an-id", "key"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void diagnosticsNeverPrintTheAdminKey() {
        assertThat(new KakaoUnlinkProperties(true, "12345", "sensitive-admin-value").toString())
                .doesNotContain("sensitive-admin-value").contains("[REDACTED]");
    }
}
