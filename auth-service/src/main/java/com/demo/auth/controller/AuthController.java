package com.demo.auth.controller;

import com.demo.auth.service.AuthService;
import com.demo.common.dto.ApiResponse;
import com.demo.common.dto.LoginRequest;
import com.demo.common.dto.LoginResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.view.RedirectView;

import java.util.Map;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final AuthService authService;

    @Value("${github.client-id:your-github-client-id}")
    private String githubClientId;

    @Value("${github.client-secret:your-github-client-secret}")
    private String githubClientSecret;

    @Value("${github.redirect-uri:}")
    private String githubRedirectUri;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * 数据库用户名密码登录
     */
    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@RequestBody LoginRequest request) {
        try {
            LoginResponse response = authService.loginWithDb(request);
            return ApiResponse.success("登录成功", response);
        } catch (Exception e) {
            return ApiResponse.error(401, e.getMessage());
        }
    }

    /**
     * LDAP 登录
     */
    @PostMapping("/ldap/login")
    public ApiResponse<LoginResponse> ldapLogin(@RequestBody LoginRequest request) {
        try {
            LoginResponse response = authService.loginWithLdap(request);
            return ApiResponse.success("LDAP 登录成功", response);
        } catch (Exception e) {
            return ApiResponse.error(401, e.getMessage());
        }
    }

    /**
     * GitHub OAuth2 登录 - 获取授权 URL（API格式）
     */
    @GetMapping("/github/login")
    public ApiResponse<Map<String, String>> githubLoginUrl(HttpServletRequest request) {
        try {
            String githubAuthUrl = buildGithubAuthUrl(request);
            return ApiResponse.success(Map.of("authUrl", githubAuthUrl));
        } catch (IllegalStateException e) {
            log.error("GitHub OAuth2 配置错误: {}", e.getMessage());
            return ApiResponse.error(400, e.getMessage());
        }
    }
    
    /**
     * GitHub OAuth2 登录 - 直接重定向到 GitHub（浏览器访问）
     */
    @GetMapping("/github/login/redirect")
    public RedirectView githubLoginRedirect(HttpServletRequest request) {
        try {
            String githubAuthUrl = buildGithubAuthUrl(request);
            return new RedirectView(githubAuthUrl);
        } catch (IllegalStateException e) {
            log.error("GitHub OAuth2 配置错误: {}", e.getMessage());
            // 重定向到首页并显示错误信息
            String errorMessage;
            try {
                errorMessage = java.net.URLEncoder.encode(e.getMessage(), StandardCharsets.UTF_8.name());
            } catch (java.io.UnsupportedEncodingException ex) {
                // UTF-8 是标准字符集，理论上不会发生此异常
                log.error("UTF-8 encoding not supported", ex);
                errorMessage = java.net.URLEncoder.encode(e.getMessage());
            }
            return new RedirectView("/?githubError=" + errorMessage);
        }
    }
    
    /**
     * 构建 GitHub 授权 URL
     */
    private String buildGithubAuthUrl(HttpServletRequest request) {
        // 检查 GitHub OAuth2 配置
        if (githubClientId == null || githubClientId.isEmpty() || "your-github-client-id".equals(githubClientId)) {
            throw new IllegalStateException("GitHub OAuth2 未配置。请设置环境变量 GITHUB_CLIENT_ID 和 GITHUB_CLIENT_SECRET。");
        }
        
        String callbackUrl;
        
        // 优先使用配置的回调 URL
        if (githubRedirectUri != null && !githubRedirectUri.isEmpty()) {
            callbackUrl = githubRedirectUri;
            log.debug("使用配置的回调 URL: {}", callbackUrl);
        } else {
            // 尝试从 X-Forwarded-Host 和 X-Forwarded-Proto 构建
            String forwardedHost = request.getHeader("X-Forwarded-Host");
            String forwardedProto = request.getHeader("X-Forwarded-Proto");
            
            if (forwardedHost != null && !forwardedHost.isEmpty()) {
                String scheme = (forwardedProto != null && !forwardedProto.isEmpty()) ? forwardedProto : "http";
                callbackUrl = scheme + "://" + forwardedHost + "/auth/github/callback";
                log.debug("使用 X-Forwarded 头部构建回调 URL: {}", callbackUrl);
            } else {
                // 回退到使用 Host 头
                callbackUrl = request.getScheme() + "://" + request.getHeader("Host") + "/auth/github/callback";
                log.debug("使用 Host 头构建回调 URL: {}", callbackUrl);
            }
        }
        
        // 对 redirect_uri 参数进行 URL 编码
        String encodedCallbackUrl;
        try {
            encodedCallbackUrl = URLEncoder.encode(callbackUrl, StandardCharsets.UTF_8.name()).replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException e) {
            // UTF-8 是标准字符集，理论上不会发生此异常
            log.error("UTF-8 encoding not supported", e);
            encodedCallbackUrl = URLEncoder.encode(callbackUrl).replace("+", "%20");
        }
        
        String githubAuthUrl = "https://github.com/login/oauth/authorize"
                + "?client_id=" + githubClientId
                + "&redirect_uri=" + encodedCallbackUrl
                + "&scope=user:email";
        log.info("GitHub 授权 URL: {}", githubAuthUrl);
        return githubAuthUrl;
    }

    /**
     * GitHub OAuth2 回调 - 用 code 换 token，再获取用户信息
     */
    @GetMapping("/github/callback")
    public ApiResponse<LoginResponse> githubCallback(@RequestParam("code") String code) {
        try {
            LoginResponse response = authService.loginWithGithub(code);
            return ApiResponse.success("GitHub 登录成功", response);
        } catch (Exception e) {
            log.error("GitHub OAuth2 回调失败: {}", e.getMessage());
            return ApiResponse.error(401, "GitHub OAuth2 认证失败: " + e.getMessage());
        }
    }

    @GetMapping("/health")
    public ApiResponse<String> health() {
        return ApiResponse.success("Auth Service is running");
    }
}
