package com.example.demo.common.web;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.example.demo.common.exception.InvalidCsrfTokenException;
import com.example.demo.member.controller.MemberController;
import com.example.demo.member.dto.MemberProfileDTO;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

@ControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(InvalidCsrfTokenException.class)
    public Object handleInvalidCsrf(InvalidCsrfTokenException ex, HttpServletRequest request) {
        log.warn("CSRF 驗證失敗 [{} {}]: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        return buildErrorResponse(
                request,
                HttpStatus.FORBIDDEN,
                "安全驗證失敗（403 Forbidden）",
                ex.getMessage()
        );
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public Object handleMethodNotSupported(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        log.warn("不支援的 HTTP 方法 [{} {}]: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        String supported = ex.getSupportedMethods() != null ? String.join(", ", ex.getSupportedMethods()) : "POST";
        return buildErrorResponse(
                request,
                HttpStatus.METHOD_NOT_ALLOWED,
                "不支援的請求方式（405 Method Not Allowed）",
                "此路徑不接受 " + ex.getMethod() + " 請求，請改由頁面操作送出（支援方法：" + supported + "）。"
        );
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public Object handleNoResourceFound(NoResourceFoundException ex, HttpServletRequest request) {
        String uri = request.getRequestURI();
        if ("/favicon.ico".equals(uri)) {
            return ResponseEntity.noContent().build();
        }
        log.warn("找不到靜態資源或路徑 [{} {}]: {}", request.getMethod(), uri, ex.getMessage());
        return buildErrorResponse(
                request,
                HttpStatus.NOT_FOUND,
                "找不到頁面或資源（404 Not Found）",
                "您存取的路徑不存在，請確認網址或返回首頁。"
        );
    }

    @ExceptionHandler(DataAccessException.class)
    public Object handleDataAccessException(DataAccessException ex, HttpServletRequest request) {
        log.error("資料庫存取異常 [{} {}]", request.getMethod(), request.getRequestURI(), ex);
        return buildErrorResponse(
                request,
                HttpStatus.SERVICE_UNAVAILABLE,
                "資料庫服務暫時無法使用（503 Service Unavailable）",
                "系統目前無法連線至資料庫，請稍後再試。"
        );
    }

    @ExceptionHandler(Exception.class)
    public Object handleUnexpectedException(Exception ex, HttpServletRequest request) {
        log.error("未預期的系統例外 [{} {}]", request.getMethod(), request.getRequestURI(), ex);
        return buildErrorResponse(
                request,
                HttpStatus.INTERNAL_SERVER_ERROR,
                "系統發生未預期的錯誤（500 Internal Server Error）",
                "伺服器處理請求時發生異常，請稍後再試或返回首頁。"
        );
    }

    private Object buildErrorResponse(
            HttpServletRequest request,
            HttpStatus status,
            String errorTitle,
            String errorMessage) {
        if (expectsJson(request)) {
            return ResponseEntity.status(status)
                    .cacheControl(CacheControl.noStore())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "status", status.value(),
                            "error", errorTitle,
                            "message", errorMessage
                    ));
        }

        ModelAndView mav = new ModelAndView("error/error", status);
        mav.addObject("statusCode", status.value());
        mav.addObject("errorTitle", errorTitle);
        mav.addObject("errorMessage", errorMessage);

        HttpSession session = request.getSession(false);
        if (session != null) {
            Object loginAttr = session.getAttribute(MemberController.SESSION_LOGIN_MEMBER);
            if (loginAttr instanceof MemberProfileDTO profile) {
                mav.addObject("loginMember", profile);
            }
            mav.addObject("csrfToken", CsrfTokenManager.getToken(session));
        }
        return mav;
    }

    private boolean expectsJson(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri != null && uri.endsWith("/member/count")) {
            return true;
        }
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        return accept != null && accept.contains(MediaType.APPLICATION_JSON_VALUE)
                && !accept.contains(MediaType.TEXT_HTML_VALUE);
    }
}
