package com.artsync.controller;

import com.artsync.config.KakaoUnlinkProperties;
import com.artsync.service.KakaoUnlinkService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class KakaoUnlinkController {
    public static final String PATH = "/api/webhooks/kakao/unlink";
    private static final Logger log = LoggerFactory.getLogger(KakaoUnlinkController.class);
    private final KakaoUnlinkProperties properties;
    private final KakaoUnlinkService service;

    public KakaoUnlinkController(KakaoUnlinkProperties properties, KakaoUnlinkService service) {
        this.properties = properties;
        this.service = service;
    }

    @RequestMapping(path = PATH, method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<Void> unlink(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                        @RequestParam MultiValueMap<String, String> params) {
        if (!properties.enabled()) {
            return ResponseEntity.notFound().build();
        }
        byte[] expected = ("KakaoAK " + properties.adminKey()).getBytes(StandardCharsets.UTF_8);
        byte[] supplied = (auth == null ? "" : auth).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, supplied)) {
            return ResponseEntity.status(401).build();
        }
        String appId = singleValue(params, "app_id");
        String kakaoId = singleValue(params, "user_id");
        if (appId == null || kakaoId == null || !kakaoId.matches("[1-9][0-9]{0,19}")) {
            return ResponseEntity.badRequest().build();
        }
        if (!properties.appId().equals(appId)) {
            return ResponseEntity.status(403).build();
        }
        try {
            service.unlink(kakaoId);
        } catch (RuntimeException exception) {
            // Kakao requires 200 for processing failures; alert operators without logging credentials or IDs.
            log.error("Kakao unlink cleanup failed ({}); manual reconciliation is required.",
                    exception.getClass().getSimpleName());
        }
        return ResponseEntity.ok().build();
    }

    private String singleValue(MultiValueMap<String, String> params, String name) {
        var values = params.get(name);
        return values != null && values.size() == 1 ? values.get(0) : null;
    }
}
