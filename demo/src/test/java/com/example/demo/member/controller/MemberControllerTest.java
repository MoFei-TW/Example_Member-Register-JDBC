package com.example.demo.member.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.example.demo.common.web.CsrfTokenManager;
import com.example.demo.common.web.GlobalExceptionHandler;
import com.example.demo.common.web.GlobalViewModelAdvice;
import com.example.demo.infrastructure.SecurityConfig;
import com.example.demo.member.dto.LoginRequest;
import com.example.demo.member.dto.MemberProfileDTO;
import com.example.demo.member.dto.RegisterRequest;
import com.example.demo.member.service.MemberService;

import jakarta.servlet.http.HttpSession;

@WebMvcTest(MemberController.class)
@Import({ SecurityConfig.class, GlobalViewModelAdvice.class, GlobalExceptionHandler.class })
class MemberControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MemberService memberService;

    @Test
    @DisplayName("GET /member/count 回傳 JSON 總人數、附帶 Cache-Control: no-store 且不主動建立 Session")
    void count_returnsJsonWithNoStoreAndNoSessionCreated() throws Exception {
        when(memberService.count()).thenReturn(7L);

        MvcResult result = mockMvc.perform(get("/member/count"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.count").value(7))
                .andReturn();

        assertNull(result.getRequest().getSession(false));
    }

    @Test
    @DisplayName("POST /member/register 缺少 CSRF 權杖時應回傳 403 Forbidden 與全域錯誤頁")
    void registerPost_withoutCsrf_returns403() throws Exception {
        mockMvc.perform(post("/member/register")
                        .param("account", "alice01")
                        .param("password", "Secret123!")
                        .param("username", "王小明")
                        .param("email", "alice@example.com")
                        .param("phone", "0931549433"))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/error"))
                .andExpect(model().attribute("statusCode", 403));
    }

    @Test
    @DisplayName("POST /member/register 攜帶有效 CSRF 權杖成功註冊並清空表單 DTO")
    void registerPost_withValidCsrf_succeeds() throws Exception {
        MockHttpSession session = createSessionWithCsrf("test-csrf-token");
        when(memberService.register(any(RegisterRequest.class))).thenReturn("註冊成功：王小明");

        mockMvc.perform(post("/member/register")
                        .session(session)
                        .param(CsrfTokenManager.PARAM_NAME, "test-csrf-token")
                        .param("account", "alice01")
                        .param("password", "Secret123!")
                        .param("username", "王小明")
                        .param("email", "alice@example.com")
                        .param("phone", "0931549433"))
                .andExpect(status().isOk())
                .andExpect(view().name("member/register"))
                .andExpect(model().attribute("message", "註冊成功：王小明"))
                .andExpect(content().string(not(containsString("Secret123!"))));
    }

    @Test
    @DisplayName("POST /member/login 成功時刷新 Session、輪換 CSRF 權杖、寫入安全 Cookie 並切換已登入導覽列")
    void loginPost_success_rotatesSessionAndCsrfSetsSecureCookie() throws Exception {
        MockHttpSession oldSession = createSessionWithCsrf("old-csrf-token");
        String oldSessionId = oldSession.getId();
        MemberProfileDTO profile = new MemberProfileDTO(1, "alice01", "王小明", "alice@example.com", "0931-549-433");
        when(memberService.login(any(LoginRequest.class))).thenReturn(Optional.of(profile));

        MvcResult result = mockMvc.perform(post("/member/login")
                        .session(oldSession)
                        .param(CsrfTokenManager.PARAM_NAME, "old-csrf-token")
                        .param("account", "alice01")
                        .param("password", "Secret123!"))
                .andExpect(status().isOk())
                .andExpect(view().name("member/login"))
                .andExpect(model().attribute("message", "登入成功：王小明"))
                .andExpect(content().string(containsString("已登入：王小明")))
                .andExpect(content().string(containsString("/member/logout")))
                .andExpect(content().string(not(containsString("Secret123!"))))
                .andReturn();

        HttpSession newSession = result.getRequest().getSession(false);
        assertNotNull(newSession);
        assertNotEquals(oldSessionId, newSession.getId());
        assertEquals(profile, newSession.getAttribute(MemberController.SESSION_LOGIN_MEMBER));

        String newCsrf = CsrfTokenManager.getToken(newSession);
        assertNotNull(newCsrf);
        assertNotEquals("old-csrf-token", newCsrf);

        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(setCookie);
        assertTrue(setCookie.contains("LOGIN_MEMBER=alice01"));
        assertTrue(setCookie.contains("HttpOnly"));
        assertTrue(setCookie.contains("Secure"));
        assertTrue(setCookie.contains("SameSite=Lax"));
    }

    @Test
    @DisplayName("GET /member/logout 應被拒絕並回傳 405 Method Not Allowed")
    void logoutGet_methodNotAllowed_returns405() throws Exception {
        mockMvc.perform(get("/member/logout"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(view().name("error/error"))
                .andExpect(model().attribute("statusCode", 405));
    }

    @Test
    @DisplayName("POST /member/logout 攜帶有效 CSRF 權杖時應作廢 Session、過期 Cookie 並導向首頁")
    void logoutPost_withValidCsrf_invalidatesSessionAndRedirectsHome() throws Exception {
        MemberProfileDTO profile = new MemberProfileDTO(1, "alice01", "王小明", "alice@example.com", "0931-549-433");
        MockHttpSession session = createAuthenticatedSession(profile, "logout-csrf-token");

        MvcResult result = mockMvc.perform(post("/member/logout")
                        .session(session)
                        .param(CsrfTokenManager.PARAM_NAME, "logout-csrf-token"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andReturn();

        assertTrue(session.isInvalid());
        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(setCookie);
        assertTrue(setCookie.contains("LOGIN_MEMBER="));
        assertTrue(setCookie.contains("Max-Age=0"));
        assertTrue(setCookie.contains("HttpOnly"));
        assertTrue(setCookie.contains("Secure"));
        assertTrue(setCookie.contains("SameSite=Lax"));
    }

    @Test
    @DisplayName("GET /member/search 未登入存取時由 AuthInterceptor 攔截導向登入頁，且登入頁會彈出提示訊息")
    void searchGet_unauthenticated_redirectsToLoginWithAlert() throws Exception {
        mockMvc.perform(get("/member/search"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/member/login?authRequired=true"));

        mockMvc.perform(get("/member/login").param("authRequired", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("member/login"))
                .andExpect(model().attribute("message", "請先登入後再使用會員搜尋功能"))
                .andExpect(content().string(containsString("alert(message)")));
    }

    @Test
    @DisplayName("POST /member/search 已登入且攜帶有效 CSRF 權杖查詢回傳 MemberProfileDTO，正確渲染公開欄位且絕不洩漏密碼")
    void searchPost_authenticatedWithValidCsrf_rendersProfileWithoutPassword() throws Exception {
        MemberProfileDTO loginUser = new MemberProfileDTO(2, "bob02", "李小華", "bob@example.com", "0922-333-444");
        MemberProfileDTO found = new MemberProfileDTO(1, "alice01", "王小明", "alice@example.com", "0931-549-433");
        MockHttpSession session = createAuthenticatedSession(loginUser, "search-csrf-token");

        when(memberService.validatePhone("0931549433")).thenReturn(null);
        when(memberService.findByPhone("0931549433")).thenReturn(Optional.of(found));

        MvcResult result = mockMvc.perform(post("/member/search")
                        .session(session)
                        .param(CsrfTokenManager.PARAM_NAME, "search-csrf-token")
                        .param("phone", "0931549433"))
                .andExpect(status().isOk())
                .andExpect(view().name("member/search"))
                .andExpect(model().attributeExists("foundMember"))
                .andExpect(content().string(containsString("alice01")))
                .andExpect(content().string(containsString("王小明")))
                .andExpect(content().string(containsString("alice@example.com")))
                .andExpect(content().string(containsString("0931-549-433")))
                .andExpect(content().string(not(containsString("<th>密碼</th>"))))
                .andExpect(content().string(not(containsString("$2a$"))))
                .andExpect(content().string(not(containsString("$2b$"))))
                .andReturn();

        Object foundAttr = result.getModelAndView().getModel().get("foundMember");
        assertInstanceOf(MemberProfileDTO.class, foundAttr);
        assertTrue(java.util.Arrays.stream(MemberProfileDTO.class.getRecordComponents())
                .noneMatch(c -> c.getName().toLowerCase().contains("password")));
    }

    @Test
    @DisplayName("全域例外處理：非預期例外回傳 500 錯誤頁且不暴露伺服器內部訊息")
    void unexpectedException_handledByGlobalAdviceWithoutLeakingDetails() throws Exception {
        MockHttpSession session = createSessionWithCsrf("err-csrf-token");
        when(memberService.register(any(RegisterRequest.class)))
                .thenThrow(new RuntimeException("INTERNAL_SECRET_SQL_ERROR"));

        mockMvc.perform(post("/member/register")
                        .session(session)
                        .param(CsrfTokenManager.PARAM_NAME, "err-csrf-token")
                        .param("account", "alice01"))
                .andExpect(status().isInternalServerError())
                .andExpect(view().name("error/error"))
                .andExpect(model().attribute("statusCode", 500))
                .andExpect(content().string(not(containsString("INTERNAL_SECRET_SQL_ERROR"))));
    }

    @Test
    @DisplayName("全域例外處理：/member/count 發生資料庫異常時回傳 503 JSON 錯誤與 no-store 標頭")
    void countApi_dataAccessException_returns503Json() throws Exception {
        when(memberService.count()).thenThrow(new DataAccessResourceFailureException("DB down"));

        mockMvc.perform(get("/member/count").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.status").value(503));
    }

    private MockHttpSession createSessionWithCsrf(String token) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CsrfTokenManager.SESSION_ATTR, token);
        return session;
    }

    private MockHttpSession createAuthenticatedSession(MemberProfileDTO profile, String token) {
        MockHttpSession session = createSessionWithCsrf(token);
        session.setAttribute(MemberController.SESSION_LOGIN_MEMBER, profile);
        return session;
    }
}
