package com.example.springbootapp.controller;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Controller;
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
@RequestMapping("/auth/facebook")
public class FacebookAuthController {

	@Value("${facebook.client-id:YOUR_FACEBOOK_APP_ID}")
	private String clientId;
	@Value("${facebook.client-secret:YOUR_FACEBOOK_APP_SECRET}")
	private String clientSecret;
	@Value("${facebook.redirect-uri:http://localhost:8082/auth/facebook/callback}")
	private String redirectUri;
	@Value("${facebook.authorize-url:https://www.facebook.com/v21.0/dialog/oauth}")
	private String authorizeUrl;
	@Value("${facebook.token-url:https://graph.facebook.com/v21.0/oauth/access_token}")
	private String tokenUrl;
	@Value("${facebook.userinfo-url:https://graph.facebook.com/me}")
	private String userInfoUrl;
	@Value("${app.oauth.spa-test-url:http://127.0.0.1:5180/sns-test}")
	private String spaTestUrl;

	private final SessionAuthService sessionAuthService;

	public FacebookAuthController(SessionAuthService sessionAuthService) {
		this.sessionAuthService = sessionAuthService;
	}

	@GetMapping("/login")
	public String login(@RequestParam(required = false) String returnTo, HttpServletRequest request) {
		OAuthReturnSupport.storeReturnTo(request, returnTo != null ? returnTo : spaTestUrl);
		String state = UUID.randomUUID().toString().replace("-", "");
		request.getSession(true).setAttribute("facebook_oauth_state", state);
		String url = UriComponentsBuilder.fromHttpUrl(require(authorizeUrl, "facebook.authorize-url"))
				.queryParam("client_id", require(clientId, "facebook.client-id"))
				.queryParam("redirect_uri", require(redirectUri, "facebook.redirect-uri"))
				.queryParam("state", state)
				.queryParam("response_type", "code")
				.queryParam("scope", "public_profile,email")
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
		Object sessionState = session != null ? session.getAttribute("facebook_oauth_state") : null;
		if (sessionState == null || !sessionState.equals(state) || code == null || code.isBlank()) {
			return fail(returnTo, "state_failed");
		}
		try {
			RestTemplate rest = new RestTemplate();
			String tokenRequestUrl = UriComponentsBuilder.fromHttpUrl(require(tokenUrl, "facebook.token-url"))
					.queryParam("client_id", require(clientId, "facebook.client-id"))
					.queryParam("client_secret", require(clientSecret, "facebook.client-secret"))
					.queryParam("redirect_uri", require(redirectUri, "facebook.redirect-uri"))
					.queryParam("code", code)
					.build()
					.toUriString();
			ResponseEntity<Map<String, Object>> tokenRes = rest.exchange(
					tokenRequestUrl,
					Objects.requireNonNull(HttpMethod.GET),
					null,
					new ParameterizedTypeReference<Map<String, Object>>() {});
			Map<String, Object> tokenMap = tokenRes.getBody();
			if (tokenMap == null || tokenMap.get("access_token") == null) {
				return fail(returnTo, "token_failed");
			}
			String accessToken = Objects.requireNonNull(tokenMap.get("access_token")).toString();
			String userRequestUrl = UriComponentsBuilder.fromHttpUrl(require(userInfoUrl, "facebook.userinfo-url"))
					.queryParam("fields", "id,name,email")
					.queryParam("access_token", accessToken)
					.build()
					.toUriString();
			ResponseEntity<Map<String, Object>> userRes = rest.exchange(
					userRequestUrl,
					Objects.requireNonNull(HttpMethod.GET),
					null,
					new ParameterizedTypeReference<Map<String, Object>>() {});
			Map<String, Object> fbUser = userRes.getBody() != null ? userRes.getBody() : new LinkedHashMap<>();
			HttpSession loginSession = request.getSession(true);
			sessionAuthService.loginFromFacebook(loginSession, fbUser, request);
			loginSession.removeAttribute("facebook_oauth_state");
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
				OAuthReturnSupport.appendQuery(returnTo, "provider", "facebook"),
				"result", "ok");
	}

	private static String fail(String returnTo, String result) {
		return "redirect:" + OAuthReturnSupport.appendQuery(
				OAuthReturnSupport.appendQuery(returnTo, "provider", "facebook"),
				"result", result);
	}

	private static @NonNull String require(String value, String key) {
		if (value == null || value.isBlank()) {
			throw new IllegalStateException("Missing required property: " + key);
		}
		return value;
	}
}
