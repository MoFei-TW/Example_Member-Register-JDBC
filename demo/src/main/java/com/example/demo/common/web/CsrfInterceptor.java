package com.example.demo.common.web;

import java.util.Set;

import org.springframework.web.servlet.HandlerInterceptor;

import com.example.demo.common.exception.InvalidCsrfTokenException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class CsrfInterceptor implements HandlerInterceptor {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String method = request.getMethod();
        if (method != null && SAFE_METHODS.contains(method.toUpperCase())) {
            return true;
        }

        if (!CsrfTokenManager.isValid(request)) {
            throw new InvalidCsrfTokenException("安全驗證（CSRF）失敗或頁面已逾時，請重新整理頁面後再試一次。");
        }
        return true;
    }
}
