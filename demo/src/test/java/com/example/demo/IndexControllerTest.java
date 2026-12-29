package com.example.demo;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.example.demo.common.web.CsrfTokenManager;
import com.example.demo.common.web.GlobalExceptionHandler;
import com.example.demo.common.web.GlobalViewModelAdvice;
import com.example.demo.index.IndexController;
import com.example.demo.infrastructure.SecurityConfig;
import com.example.demo.member.controller.MemberController;
import com.example.demo.member.dto.MemberProfileDTO;
import com.example.demo.member.service.MemberService;

@WebMvcTest(IndexController.class)
@Import({ SecurityConfig.class, GlobalViewModelAdvice.class, GlobalExceptionHandler.class })
class IndexControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MemberService memberService;

    @Test
    @DisplayName("GET / 未登入訪客：顯示初始會員人數與完整 5 項導覽按鈕，且搜尋按鈕附帶登入提示與導向")
    void index_guest_rendersCountAndGuestNavbar() throws Exception {
        when(memberService.count()).thenReturn(12L);

        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("index/index"))
                .andExpect(model().attribute("memberCount", 12L))
                .andExpect(content().string(containsString(">12<")))
                .andExpect(content().string(containsString("/member/register")))
                .andExpect(content().string(containsString("/member/login")))
                .andExpect(content().string(containsString("請先登入後再使用會員搜尋功能")))
                .andExpect(content().string(containsString("action=\"/member/logout\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andExpect(content().string(not(containsString("class=\"layout-user\""))));
    }

    @Test
    @DisplayName("GET / 已登入會員：保留完整導覽按鈕並額外顯示已登入會員姓名徽章")
    void index_authenticated_rendersAuthenticatedNavbar() throws Exception {
        when(memberService.count()).thenReturn(12L);
        MemberProfileDTO profile = new MemberProfileDTO(1, "alice01", "王小明", "alice@example.com", "0931-549-433");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(MemberController.SESSION_LOGIN_MEMBER, profile);
        session.setAttribute(CsrfTokenManager.SESSION_ATTR, "home-csrf");

        mockMvc.perform(get("/").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("index/index"))
                .andExpect(content().string(containsString("已登入：王小明")))
                .andExpect(content().string(containsString("/member/search")))
                .andExpect(content().string(containsString("action=\"/member/logout\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    @DisplayName("GET /favicon.ico：回傳 204 No Content，避免產生未預期 500 例外")
    void favicon_returnsNoContent() throws Exception {
        mockMvc.perform(get("/favicon.ico"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("GET 不存在路徑：回傳 404 錯誤頁面")
    void missingResource_returnsNotFoundErrorView() throws Exception {
        mockMvc.perform(get("/non-existent-page"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/error"))
                .andExpect(model().attribute("statusCode", 404));
    }
}
