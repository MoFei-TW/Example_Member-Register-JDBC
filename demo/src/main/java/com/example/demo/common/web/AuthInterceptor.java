package com.example.demo.common.web;

import java.io.IOException;

import org.springframework.web.servlet.HandlerInterceptor;

import com.example.demo.member.controller.MemberController;
import com.example.demo.member.dto.MemberProfileDTO;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

public class AuthInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(MemberController.SESSION_LOGIN_MEMBER) instanceof MemberProfileDTO) {
            return true;
        }

        response.sendRedirect(request.getContextPath() + "/member/login?authRequired=true");
        return false;
    }
}
