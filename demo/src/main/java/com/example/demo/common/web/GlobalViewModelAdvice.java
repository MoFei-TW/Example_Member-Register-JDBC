package com.example.demo.common.web;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.example.demo.member.controller.MemberController;
import com.example.demo.member.dto.MemberProfileDTO;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

@ControllerAdvice
public class GlobalViewModelAdvice {

    @ModelAttribute("loginMember")
    public MemberProfileDTO loginMember(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object attribute = session.getAttribute(MemberController.SESSION_LOGIN_MEMBER);
        return attribute instanceof MemberProfileDTO profile ? profile : null;
    }

    @ModelAttribute("csrfToken")
    public String csrfToken(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri != null && uri.endsWith("/member/count")) {
            return CsrfTokenManager.getToken(request.getSession(false));
        }
        HttpSession session = request.getSession(true);
        return CsrfTokenManager.getOrCreateToken(session);
    }
}
