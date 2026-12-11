package com.example.springbootapp.controller;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * SNS 로그인(카카오·네이버·구글·페이스북·인스타그램·X) 연동 설정 상태.
 */
@RestController
@RequestMapping("/api/auth")
public class OAuthProvidersApiController {

	@Value("${kakao.client-id:}")
	private String kakaoClientId;
	@Value("${kakao.redirect-uri:}")
	private String kakaoRedirectUri;
	@Value("${naver.client-id:}")
	private String naverClientId;
	@Value("${naver.client-secret:}")
	private String naverClientSecret;
	@Value("${naver.redirect-uri:}")
	private String naverRedirectUri;
	@Value("${google.client-id:}")
	private String googleClientId;
	@Value("${google.client-secret:}")
	private String googleClientSecret;
	@Value("${google.redirect-uri:}")
	private String googleRedirectUri;
	@Value("${facebook.client-id:}")
	private String facebookClientId;
	@Value("${facebook.client-secret:}")
	private String facebookClientSecret;
	@Value("${facebook.redirect-uri:}")
	private String facebookRedirectUri;
	@Value("${instagram.client-id:}")
	private String instagramClientId;
	@Value("${instagram.client-secret:}")
	private String instagramClientSecret;
	@Value("${instagram.redirect-uri:}")
	private String instagramRedirectUri;
	@Value("${x.client-id:}")
	private String xClientId;
	@Value("${x.redirect-uri:}")
	private String xRedirectUri;
	@Value("${app.oauth.spa-test-url:http://127.0.0.1:5180/sns-test}")
	private String spaTestUrl;
	@Value("${server.port:8082}")
	private int serverPort;

	@GetMapping("/oauth-providers")
	public ResponseEntity<Map<String, Object>> providers() {
		List<Map<String, Object>> providers = new ArrayList<>();
		providers.add(provider("kakao", "카카오", "/auth/kakao/login", kakaoRedirectUri,
				isConfigured(kakaoClientId),
				"developers.kakao.com → REST API 키 · Redirect URI"));
		providers.add(provider("naver", "네이버", "/auth/naver/login", naverRedirectUri,
				isConfigured(naverClientId) && isConfigured(naverClientSecret),
				"developers.naver.com → Client ID/Secret · Callback URL"));
		providers.add(provider("google", "구글", "/auth/google/login", googleRedirectUri,
				isConfigured(googleClientId) && isConfigured(googleClientSecret),
				"Google Cloud Console → OAuth 클라이언트 · 리디렉션 URI"));
		providers.add(provider("facebook", "페이스북", "/auth/facebook/login", facebookRedirectUri,
				isConfigured(facebookClientId) && isConfigured(facebookClientSecret),
				"developers.facebook.com → 앱 ID/시크릿 · Valid OAuth Redirect URIs"));
		providers.add(provider("instagram", "인스타그램", "/auth/instagram/login", instagramRedirectUri,
				isConfigured(instagramClientId) && isConfigured(instagramClientSecret),
				"Meta 앱 → Instagram · Valid OAuth Redirect URIs (Basic Display/Login)"));
		providers.add(provider("x", "X", "/auth/x/login", xRedirectUri,
				isConfigured(xClientId),
				"developer.x.com → OAuth 2.0 Client ID · Callback URI (PKCE)"));

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("success", true);
		body.put("spaTestUrl", spaTestUrl);
		body.put("backendPort", serverPort);
		body.put("providers", providers);
		body.put("hint", "키는 application-local.properties 에 넣고 Spring을 재시작하세요. 콜백은 Spring 포트(" + serverPort + ") 기준입니다.");
		return ResponseEntity.ok(body);
	}

	private static Map<String, Object> provider(
			String id,
			String label,
			String loginPath,
			String redirectUri,
			boolean configured,
			String consoleHint) {
		Map<String, Object> row = new LinkedHashMap<>();
		row.put("id", id);
		row.put("label", label);
		row.put("loginPath", loginPath);
		row.put("redirectUri", redirectUri);
		row.put("configured", configured);
		row.put("consoleHint", consoleHint);
		return row;
	}

	private static boolean isConfigured(String value) {
		if (value == null || value.isBlank()) {
			return false;
		}
		String v = value.trim();
		return !v.startsWith("YOUR_")
				&& !v.contains("발급")
				&& !v.equalsIgnoreCase("changeme");
	}
}
