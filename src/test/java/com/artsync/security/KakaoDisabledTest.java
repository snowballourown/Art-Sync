package com.artsync.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class KakaoDisabledTest {
    @Autowired MockMvc mvc;

    @Test
    void applicationStartsWithoutKakaoSecrets() throws Exception {
        mvc.perform(get("/api/auth/providers")).andExpect(status().isOk())
                .andExpect(content().json("{\"kakao\":false}", true));
        mvc.perform(get("/index.html")).andExpect(status().isOk());
        mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void unlinkIsDisabledUnlessExplicitlyConfigured() throws Exception {
        mvc.perform(get("/api/webhooks/kakao/unlink")).andExpect(status().isNotFound());
        mvc.perform(post("/api/webhooks/kakao/unlink")).andExpect(status().isNotFound());
    }
}
