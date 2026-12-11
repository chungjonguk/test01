package com.example.springbootapp.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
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
 * X (Twitter) OAuth 2.0 + PKCE.
 */
@Controller
@RequestMapping("/auth/x")
public class XAuthController {

	@Value("${x.client-id:YOUR_X_CLIENT_ID}")
	private String clientId;
	@Value("${x.client-secret:}")
	private String clientSecret;
	@Value("${x.redirect-uri:http://localhost:8082/auth/x/callback}")
	private String redirectUri;
	@Value("${x.authorize-url:https://twitter.com/i/oauth2/authorize}")
	private String authorizeUrl;
	@Value("${x.token-url:https://api.twitter.com/2/oauth2/token}")
	private String tokenUrl;
	@Value("${x.userinfo-url:https://api.twitter.com/2/users/me}")
	private String userInfoUrl;
	@Value("${app.oauth.spa-test-url:http://127.0.0.1:5180/sns-test}")
	private String spaTestUrl;

	private final SessionAuthService sessionAuthService;

	public XAuthController(SessionAuthService sessionAuthService) {
		this.sessionAuthService = sessionAuthService;
	}

	@GetMapping("/login")
	public String login(@RequestParam(required = false) String returnTo, HttpServletRequest request) throws Exception {
		OAuthReturnSupport.storeReturnTo(request, returnTo != null ? returnTo : spaTestUrl);
		String state = UUID.randomUUID().toString().replace("-", "");
		String verifier = createCodeVerifier();
		String challenge = createCodeChallenge(verifier);
		HttpSession session = request.getSession(true);
		session.setAttribute("x_oauth_state", state);
		session.setAttribute("x_oauth_verifier", verifier);
		String url = UriComponentsBuilder.fromHttpUrl(require(authorizeUrl, "x.authorize-url"))
				.queryParam("response_type", "code")
				.queryParam("client_id", require(clientId, "x.client-id"))
				.queryParam("redirect_uri", require(redirectUri, "x.redirect-uri"))
				.queryParam("scope", "tweet.read users.read offline.access")
				.queryParam("state", state)
				.queryParam("code_challenge", challenge)
				.queryParam("code_challenge_method", "S256")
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
		Object sessionState = session != null ? session.getAttribute("x_oauth_state") : null;
		Object verifierObj = session != null ? session.getAttribute("x_oauth_verifier") : null;
		if (sessionState == null || !sessionState.equals(state) || code == null || code.isBlank() || verifierObj == null) {
			return fail(returnTo, "state_failed");
		}
		String verifier = verifierObj.toString();
		try {
			RestTemplate rest = new RestTemplate();
			HttpHeaders headers = new HttpHeaders();
			headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
			headers.setAccept(Objects.requireNonNull(List.of(MediaType.APPLICATION_JSON)));
			if (clientSecret != null && !clientSecret.isBlank() && !clientSecret.startsWith("YOUR_")) {
				headers.setBasicAuth(clientId, clientSecret, StandardCharsets.UTF_8);
			}
			MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
			body.add("grant_type", "authorization_code");
			body.add("code", code);
			body.add("redirect_uri", require(redirectUri, "x.redirect-uri"));
			body.add("client_id", require(clientId, "x.client-id"));
			body.add("code_verifier", verifier);
			ResponseEntity<Map<String, Object>> tokenRes = rest.exchange(
					require(tokenUrl, "x.token-url"),
					Objects.requireNonNull(HttpMethod.POST),
					new HttpEntity<>(body, headers),
					new ParameterizedTypeReference<Map<String, Object>>() {});
			Map<String, Object> tokenMap = tokenRes.getBody();
			if (tokenMap == null || tokenMap.get("access_token") == null) {
				return fail(returnTo, "token_failed");
			}
			String accessToken = Objects.requireNonNull(tokenMap.get("access_token")).toString();
			HttpHeaders userHeaders = new HttpHeaders();
			userHeaders.setBearerAuth(accessToken);
			userHeaders.setAccept(Objects.requireNonNull(List.of(MediaType.APPLICATION_JSON)));
			String userRequestUrl = UriComponentsBuilder.fromHttpUrl(require(userInfoUrl, "x.userinfo-url"))
					.queryParam("user.fields", "id,name,username")
					.build()
					.toUriString();
			ResponseEntity<Map<String, Object>> userRes = rest.exchange(
					userRequestUrl,
					Objects.requireNonNull(HttpMethod.GET),
					new HttpEntity<>(userHeaders),
					new ParameterizedTypeReference<Map<String, Object>>() {});
			Map<String, Object> payload = userRes.getBody() != null ? userRes.getBody() : Map.of();
			@SuppressWarnings("unchecked")
			Map<String, Object> xUser = payload.get("data") instanceof Map<?, ?> data
					? (Map<String, Object>) data
					: new LinkedHashMap<>(payload);
			HttpSession loginSession = request.getSession(true);
			sessionAuthService.loginFromX(loginSession, xUser, request);
			loginSession.removeAttribute("x_oauth_state");
			loginSession.removeAttribute("x_oauth_verifier");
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
				OAuthReturnSupport.appendQuery(returnTo, "provider", "x"),
				"result", "ok");
	}

	private static String fail(String returnTo, String result) {
		return "redirect:" + OAuthReturnSupport.appendQuery(
				OAuthReturnSupport.appendQuery(returnTo, "provider", "x"),
				"result", result);
	}

	private static String createCodeVerifier() {
		byte[] bytes = new byte[32];
		new SecureRandom().nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private static String createCodeChallenge(String verifier) throws Exception {
		MessageDigest md = MessageDigest.getInstance("SHA-256");
		byte[] digest = md.digest(verifier.getBytes(StandardCharsets.US_ASCII));
		return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
	}

	private static @NonNull String require(String value, String key) {
		if (value == null || value.isBlank()) {
			throw new IllegalStateException("Missing required property: " + key);
		}
		return value;
	}
}
