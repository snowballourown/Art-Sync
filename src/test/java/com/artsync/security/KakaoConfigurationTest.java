package com.artsync.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "KAKAO_CLIENT_ID=test-client", "KAKAO_CLIENT_SECRET=test-secret",
        "KAKAO_REDIRECT_URI=https://bbibbiart.kr/login/oauth2/code/kakao"
})
@ActiveProfiles({"local", "kakao"})
class KakaoConfigurationTest {
    @Autowired ClientRegistrationRepository clients;

    @Test
    void kakaoProfileBindsEnvironmentAndUsesPostClientAuthentication() {
        var client = clients.findByRegistrationId("kakao");
        assertThat(client.getClientId()).isEqualTo("test-client");
        assertThat(client.getClientSecret()).isEqualTo("test-secret");
        assertThat(client.getClientAuthenticationMethod()).isEqualTo(ClientAuthenticationMethod.CLIENT_SECRET_POST);
        assertThat(client.getRedirectUri()).isEqualTo("https://bbibbiart.kr/login/oauth2/code/kakao");
        assertThat(client.getScopes()).containsExactly("profile_nickname");
        assertThat(client.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName()).isEqualTo("id");
    }
}
