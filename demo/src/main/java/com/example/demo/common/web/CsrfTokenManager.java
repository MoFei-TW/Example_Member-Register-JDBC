package com.example.demo.common.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

public final class CsrfTokenManager {

    public static final String SESSION_ATTR = "CSRF_TOKEN";

    public static final String PARAM_NAME = "_csrf";

    public static final String HEADER_NAME = "X-CSRF-TOKEN";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int TOKEN_BYTE_LENGTH = 32;

    private CsrfTokenManager() {
    }

    public static String getOrCreateToken(HttpSession session) {
        Object existing = session.getAttribute(SESSION_ATTR);
        if (existing instanceof String token && !token.isBlank()) {
            return token;
        }
        return rotateToken(session);
    }

    public static String getToken(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object existing = session.getAttribute(SESSION_ATTR);
        return (existing instanceof String token && !token.isBlank()) ? token : null;
    }

    public static String rotateToken(HttpSession session) {
        String token = generateToken();
        session.setAttribute(SESSION_ATTR, token);
        return token;
    }

    public static boolean isValid(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        String expectedToken = getToken(session);
        if (expectedToken == null) {
            return false;
        }

        String submittedToken = request.getParameter(PARAM_NAME);
        if (submittedToken == null || submittedToken.isBlank()) {
            submittedToken = request.getHeader(HEADER_NAME);
        }
        if (submittedToken == null || submittedToken.isBlank()) {
            return false;
        }

        return MessageDigest.isEqual(
                expectedToken.getBytes(StandardCharsets.UTF_8),
                submittedToken.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTE_LENGTH];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
