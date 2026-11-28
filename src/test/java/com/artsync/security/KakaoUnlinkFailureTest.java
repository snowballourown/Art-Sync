package com.artsync.security;

import com.artsync.config.KakaoUnlinkProperties;
import com.artsync.controller.KakaoUnlinkController;
import com.artsync.service.KakaoAccountService;
import com.artsync.service.KakaoUnlinkService;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class KakaoUnlinkFailureTest {
    @Test
    void databaseFailureStillExpiresSessionsAndReturnsKakaosRequiredAcknowledgement() {
        var accounts = mock(KakaoAccountService.class);
        var registry = new SessionRegistryImpl();
        registry.registerNewSession("session-id", AppPrincipal.kakao("1234", "", null));
        doThrow(new DataAccessResourceFailureException("test database unavailable")).when(accounts).unlink("1234");
        var service = new KakaoUnlinkService(accounts, registry);
        var controller = new KakaoUnlinkController(new KakaoUnlinkProperties(true, "12345", "test-admin"), service);
        var params = new LinkedMultiValueMap<String, String>();
        params.add("app_id", "12345");
        params.add("user_id", "1234");

        assertThat(controller.unlink("KakaoAK test-admin", params).getStatusCode().value()).isEqualTo(200);
        assertThat(registry.getSessionInformation("session-id").isExpired()).isTrue();
        verify(accounts).unlink("1234");
    }
}
