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

@Controller
@RequestMapping("/auth/google")
public class GoogleAuthController {

	@Value("${google.client-id:YOUR_GOOGLE_CLIENT_ID}")
	private String clientId;
	@Value("${google.client-secret:YOUR_GOOGLE_CLIENT_SECRET}")
	private String clientSecret;
	@Value("${google.redirect-uri:http://localhost:8082/auth/google/callback}")
	private String redirectUri;
	@Value("${google.authorize-url:https://accounts.google.com/o/oauth2/v2/auth}")
	private String authorizeUrl;
	@Value("${google.token-url:https://oauth2.googleapis.com/token}")
	private String tokenUrl;
	@Value("${google.userinfo-url:https://openidconnect.googleapis.com/v1/userinfo}")
	private String userInfoUrl;
	@Value("${app.oauth.spa-test-url:http://127.0.0.1:5180/pages/authentication/social-test}")
	private String spaTestUrl;

	private final SessionAuthService sessionAuthService;

	public GoogleAuthController(SessionAuthService sessionAuthService) {
		this.sessionAuthService = sessionAuthService;
	}

	@GetMapping("/login")
	public String login(
			@RequestParam(required = false) String returnTo,
			HttpServletRequest request) {
		OAuthReturnSupport.storeReturnTo(request, returnTo != null ? returnTo : spaTestUrl);
		String state = UUID.randomUUID().toString().replace("-", "");
		request.getSession(true).setAttribute("google_oauth_state", state);
		String url = UriComponentsBuilder.fromHttpUrl(requireProperty(authorizeUrl, "google.authorize-url"))
				.queryParam("response_type", "code")
				.queryParam("client_id", requireProperty(clientId, "google.client-id"))
				.queryParam("redirect_uri", requireProperty(redirectUri, "google.redirect-uri"))
				.queryParam("scope", "openid email profile")
				.queryParam("state", state)
				.queryParam("access_type", "online")
				.queryParam("prompt", "select_account")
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
		String returnTo = OAuthReturnSupport.takeReturnTo(session);
		if (returnTo == null || returnTo.isBlank()) {
			returnTo = spaTestUrl;
		}
		if (error != null && !error.isBlank()) {
			return "redirect:" + OAuthReturnSupport.appendQuery(
					OAuthReturnSupport.appendQuery(returnTo, "provider", "google"),
					"result", "error");
		}
		Object sessionState = session != null ? session.getAttribute("google_oauth_state") : null;
		if (sessionState == null || !sessionState.equals(state) || code == null || code.isBlank()) {
			return "redirect:" + OAuthReturnSupport.appendQuery(
					OAuthReturnSupport.appendQuery(returnTo, "provider", "google"),
					"result", "state_failed");
		}
		try {
			RestTemplate restTemplate = new RestTemplate();
			HttpHeaders tokenHeaders = new HttpHeaders();
			tokenHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
			tokenHeaders.setAccept(Objects.requireNonNull(List.of(MediaType.APPLICATION_JSON)));
			MultiValueMap<String, String> tokenBody = new LinkedMultiValueMap<>();
			tokenBody.add("grant_type", "authorization_code");
			tokenBody.add("client_id", requireProperty(clientId, "google.client-id"));
			tokenBody.add("client_secret", requireProperty(clientSecret, "google.client-secret"));
			tokenBody.add("redirect_uri", requireProperty(redirectUri, "google.redirect-uri"));
			tokenBody.add("code", code);
			ResponseEntity<Map<String, Object>> tokenResponse = restTemplate.exchange(
					requireProperty(tokenUrl, "google.token-url"),
					Objects.requireNonNull(HttpMethod.POST),
					new HttpEntity<>(tokenBody, tokenHeaders),
					new ParameterizedTypeReference<Map<String, Object>>() {});
			Map<String, Object> tokenMap = tokenResponse.getBody();
			if (tokenMap == null || tokenMap.get("access_token") == null) {
				return "redirect:" + OAuthReturnSupport.appendQuery(
						OAuthReturnSupport.appendQuery(returnTo, "provider", "google"),
						"result", "token_failed");
			}
			String accessToken = Objects.requireNonNull(tokenMap.get("access_token")).toString();
			HttpHeaders userHeaders = new HttpHeaders();
			userHeaders.setBearerAuth(accessToken);
			userHeaders.setAccept(Objects.requireNonNull(List.of(MediaType.APPLICATION_JSON)));
			ResponseEntity<Map<String, Object>> userResponse = restTemplate.exchange(
					requireProperty(userInfoUrl, "google.userinfo-url"),
					Objects.requireNonNull(HttpMethod.GET),
					new HttpEntity<>(userHeaders),
					new ParameterizedTypeReference<Map<String, Object>>() {});
			Map<String, Object> googleUser = userResponse.getBody() != null
					? userResponse.getBody()
					: new LinkedHashMap<>();
			HttpSession loginSession = request.getSession(true);
			sessionAuthService.loginFromGoogle(loginSession, googleUser, request);
			loginSession.removeAttribute("google_oauth_state");
			return "redirect:" + OAuthReturnSupport.appendQuery(
					OAuthReturnSupport.appendQuery(returnTo, "provider", "google"),
					"result", "ok");
		} catch (Exception ex) {
			return "redirect:" + OAuthReturnSupport.appendQuery(
					OAuthReturnSupport.appendQuery(returnTo, "provider", "google"),
					"result", "exception");
		}
	}

	private static @NonNull String requireProperty(String value, String key) {
		if (value == null || value.isBlank()) {
			throw new IllegalStateException("Missing required property: " + key);
		}
		return value;
	}
}
