package com.example.springbootapp.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * 소셜 로그인 후 SPA 테스트 페이지로 돌아갈 주소를 세션에 보관한다.
 */
public final class OAuthReturnSupport {

	public static final String SESSION_KEY = "oauth_spa_return_to";

	private OAuthReturnSupport() {
	}

	public static void storeReturnTo(HttpServletRequest request, String returnTo) {
		if (returnTo == null || returnTo.isBlank()) {
			return;
		}
		String trimmed = returnTo.trim();
		if (!isAllowedReturnTo(trimmed)) {
			return;
		}
		request.getSession(true).setAttribute(SESSION_KEY, trimmed);
	}

	public static String takeReturnTo(HttpSession session) {
		if (session == null) {
			return null;
		}
		Object value = session.getAttribute(SESSION_KEY);
		session.removeAttribute(SESSION_KEY);
		if (value == null) {
			return null;
		}
		String url = value.toString().trim();
		return isAllowedReturnTo(url) ? url : null;
	}

	public static String appendQuery(String base, String name, String value) {
		if (base == null || base.isBlank()) {
			return base;
		}
		String sep = base.contains("?") ? "&" : "?";
		return base + sep + name + "=" + java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
	}

	private static boolean isAllowedReturnTo(String url) {
		if (url.startsWith("/")) {
			return !url.startsWith("//") && !url.contains("://");
		}
		return url.startsWith("http://127.0.0.1:")
				|| url.startsWith("http://localhost:")
				|| url.startsWith("https://127.0.0.1:")
				|| url.startsWith("https://localhost:");
	}
}
