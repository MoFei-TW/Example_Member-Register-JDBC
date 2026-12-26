package com.example.demo.member.controller;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.example.demo.common.web.CsrfTokenManager;
import com.example.demo.member.dto.LoginRequest;
import com.example.demo.member.dto.MemberProfileDTO;
import com.example.demo.member.dto.RegisterRequest;
import com.example.demo.member.service.MemberService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/member")
public class MemberController {

    public static final String SESSION_LOGIN_MEMBER = "loginMember";

    public static final String LOGIN_COOKIE_NAME = "LOGIN_MEMBER";

    private static final Duration LOGIN_DURATION = Duration.ofMinutes(30);

    private final MemberService memberService;

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    @RequestMapping(path = "/register", method = { RequestMethod.GET, RequestMethod.POST })
    public String register(HttpServletRequest request, RegisterRequest registerRequest, Model model) {

        if (request.getMethod().equalsIgnoreCase("post")) {
            String message = memberService.register(registerRequest);
            model.addAttribute("message", message);

            if (message.startsWith("註冊成功")) {
                model.addAttribute("registerRequest", new RegisterRequest());
                return "member/register";
            }
        }

        model.addAttribute("registerRequest", registerRequest);
        return "member/register";
    }

    @RequestMapping(path = "/login", method = { RequestMethod.GET, RequestMethod.POST })
    public String login(
            HttpServletRequest request,
            HttpServletResponse response,
            LoginRequest loginRequest,
            @RequestParam(name = "authRequired", required = false) Boolean authRequired,
            Model model) {

        if (request.getMethod().equalsIgnoreCase("get") && Boolean.TRUE.equals(authRequired)) {
            model.addAttribute("message", "請先登入後再使用會員搜尋功能");
        }

        if (request.getMethod().equalsIgnoreCase("post")) {
            String message;
            if (loginRequest.getAccount() == null || loginRequest.getAccount().isBlank()
                    || loginRequest.getPassword() == null || loginRequest.getPassword().isEmpty()) {
                message = "登入失敗：請輸入帳號與密碼";
            } else {
                Optional<MemberProfileDTO> loggedInMember = memberService.login(loginRequest);
                if (loggedInMember.isPresent()) {
                    MemberProfileDTO authenticatedProfile = loggedInMember.get();

                    HttpSession existingSession = request.getSession(false);
                    if (existingSession != null) {
                        existingSession.invalidate();
                    }
                    HttpSession session = request.getSession(true);
                    session.setMaxInactiveInterval((int) LOGIN_DURATION.toSeconds());
                    session.setAttribute(SESSION_LOGIN_MEMBER, authenticatedProfile);
                    String rotatedCsrfToken = CsrfTokenManager.rotateToken(session);

                    model.addAttribute("loginMember", authenticatedProfile);
                    model.addAttribute("csrfToken", rotatedCsrfToken);

                    String encodedAccount = URLEncoder.encode(authenticatedProfile.account(), StandardCharsets.UTF_8);
                    ResponseCookie loginCookie = ResponseCookie.from(LOGIN_COOKIE_NAME, encodedAccount)
                            .httpOnly(true)
                            .secure(true)
                            .sameSite("Lax")
                            .path("/")
                            .maxAge(LOGIN_DURATION)
                            .build();
                    response.addHeader(HttpHeaders.SET_COOKIE, loginCookie.toString());

                    message = "登入成功：" + authenticatedProfile.username();
                } else {
                    message = "登入失敗：帳號或密碼不正確";
                }
            }

            model.addAttribute("message", message);
        }

        model.addAttribute("loginRequest", loginRequest);
        return "member/login";
    }

    @PostMapping("/logout")
    public String logout(HttpServletRequest request, HttpServletResponse response) {

        HttpSession session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(SESSION_LOGIN_MEMBER);
            session.invalidate();
        }

        ResponseCookie expiredLoginCookie = ResponseCookie.from(LOGIN_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path("/")
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, expiredLoginCookie.toString());

        return "redirect:/";
    }

    @RequestMapping(path = "/search", method = { RequestMethod.GET, RequestMethod.POST })
    public String search(
            HttpServletRequest request,
            @RequestParam(name = "phone", required = false) String phone,
            Model model) {

        String trimmedPhone = phone != null ? phone.trim() : "";
        model.addAttribute("phone", trimmedPhone);

        boolean isSearchRequest = request.getMethod().equalsIgnoreCase("post") || phone != null;
        if (isSearchRequest) {
            String validationError = memberService.validatePhone(trimmedPhone);
            if (validationError != null) {
                model.addAttribute("message", "搜尋失敗：" + validationError);
            } else {
                Optional<MemberProfileDTO> found = memberService.findByPhone(trimmedPhone);
                if (found.isPresent()) {
                    model.addAttribute("foundMember", found.get());
                } else {
                    model.addAttribute("message", "查無符合此電話號碼的會員資料");
                }
            }
        }

        return "member/search";
    }

    @GetMapping("/count")
    @ResponseBody
    public ResponseEntity<Map<String, Long>> count() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("count", memberService.count()));
    }
}
