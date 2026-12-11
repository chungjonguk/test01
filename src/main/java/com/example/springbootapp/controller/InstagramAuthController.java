package com.example.springbootapp.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Controller;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import com.example.springbootapp.auth.OAuthReturnSupport;
import com.example.springbootapp.auth.SessionAuthService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * Instagram Basic Display / Instagram Login (앱 ID·Secret) OAuth.
 */
@Controller
@RequestMapping("/auth/instagram")
public class InstagramAuthController {

	@Value("${instagram.client-id:YOUR_INSTAGRAM_APP_ID}")
	private String clientId;
	@Value("${instagram.client-secret:YOUR_INSTAGRAM_APP_SECRET}")
	private String clientSecret;
	@Value("${instagram.redirect-uri:http://localhost:8082/auth/instagram/callback}")
	private String redirectUri;
	@Value("${instagram.authorize-url:https://api.instagram.com/oauth/authorize}")
	private String authorizeUrl;
	@Value("${instagram.token-url:https://api.instagram.com/oauth/access_token}")
	private String tokenUrl;
	@Value("${instagram.userinfo-url:https://graph.instagram.com/me}")
	private String userInfoUrl;
	@Value("${app.oauth.spa-test-url:http://127.0.0.1:5180/sns-test}")
	private String spaTestUrl;

	private final SessionAuthService sessionAuthService;

	public InstagramAuthController(SessionAuthService sessionAuthService) {
		this.sessionAuthService = sessionAuthService;
	}

	@GetMapping("/login")
	public String login(@RequestParam(required = false) String returnTo, HttpServletRequest request) {
		OAuthReturnSupport.storeReturnTo(request, returnTo != null ? returnTo : spaTestUrl);
		String state = UUID.randomUUID().toString().replace("-", "");
		request.getSession(true).setAttribute("instagram_oauth_state", state);
		String url = UriComponentsBuilder.fromHttpUrl(require(authorizeUrl, "instagram.authorize-url"))
				.queryParam("client_id", require(clientId, "instagram.client-id"))
				.queryParam("redirect_uri", require(redirectUri, "instagram.redirect-uri"))
				.queryParam("scope", "user_profile,user_media")
				.queryParam("response_type", "code")
				.queryParam("state", state)
				.build()
				.toUriString();
		return "redirect:" + url;
	}

	@GetMapping("/callback")
	public String callback(
			@RequestParam(required = false) String code,
			@RequestParam(required = false) String state,
			@RequestParam(required = false) String error,
			HttpServletRequest request) {
		HttpSession session = request.getSession(false);
		String returnTo = resolveReturn(session);
		if (error != null && !error.isBlank()) {
			return fail(returnTo, "error");
		}
		Object sessionState = session != null ? session.getAttribute("instagram_oauth_state") : null;
		if (sessionState == null || !sessionState.equals(state) || code == null || code.isBlank()) {
			return fail(returnTo, "state_failed");
		}
		try {
			RestTemplate rest = new RestTemplate();
			HttpHeaders headers = new HttpHeaders();
			headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
			headers.setAccept(Objects.requireNonNull(List.of(MediaType.APPLICATION_JSON)));
			MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
			body.add("client_id", require(clientId, "instagram.client-id"));
			body.add("client_secret", require(clientSecret, "instagram.client-secret"));
			body.add("grant_type", "authorization_code");
			body.add("redirect_uri", require(redirectUri, "instagram.redirect-uri"));
			body.add("code", code);
			ResponseEntity<Map<String, Object>> tokenRes = rest.exchange(
					require(tokenUrl, "instagram.token-url"),
					Objects.requireNonNull(HttpMethod.POST),
					new HttpEntity<>(body, headers),
					new ParameterizedTypeReference<Map<String, Object>>() {});
			Map<String, Object> tokenMap = tokenRes.getBody();
			if (tokenMap == null || tokenMap.get("access_token") == null) {
				return fail(returnTo, "token_failed");
			}
			String accessToken = Objects.requireNonNull(tokenMap.get("access_token")).toString();
			String userRequestUrl = UriComponentsBuilder.fromHttpUrl(require(userInfoUrl, "instagram.userinfo-url"))
					.queryParam("fields", "id,username")
					.queryParam("access_token", accessToken)
					.build()
					.toUriString();
			ResponseEntity<Map<String, Object>> userRes = rest.exchange(
					userRequestUrl,
					Objects.requireNonNull(HttpMethod.GET),
					null,
					new ParameterizedTypeReference<Map<String, Object>>() {});
			Map<String, Object> igUser = userRes.getBody() != null ? userRes.getBody() : new LinkedHashMap<>();
			if (igUser.get("id") == null && tokenMap.get("user_id") != null) {
				igUser.put("id", tokenMap.get("user_id"));
			}
			HttpSession loginSession = request.getSession(true);
			sessionAuthService.loginFromInstagram(loginSession, igUser, request);
			loginSession.removeAttribute("instagram_oauth_state");
			return ok(returnTo);
		} catch (Exception ex) {
			return fail(returnTo, "exception");
		}
	}

	private String resolveReturn(HttpSession session) {
		String returnTo = OAuthReturnSupport.takeReturnTo(session);
		return returnTo != null && !returnTo.isBlank() ? returnTo : spaTestUrl;
	}

	private static String ok(String returnTo) {
		return "redirect:" + OAuthReturnSupport.appendQuery(
				OAuthReturnSupport.appendQuery(returnTo, "provider", "instagram"),
				"result", "ok");
	}

	private static String fail(String returnTo, String result) {
		return "redirect:" + OAuthReturnSupport.appendQuery(
				OAuthReturnSupport.appendQuery(returnTo, "provider", "instagram"),
				"result", result);
	}

	private static @NonNull String require(String value, String key) {
		if (value == null || value.isBlank()) {
			throw new IllegalStateException("Missing required property: " + key);
		}
		return value;
	}
}
