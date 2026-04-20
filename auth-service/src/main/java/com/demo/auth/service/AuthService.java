package com.demo.auth.service;

import com.demo.auth.entity.Role;
import com.demo.auth.entity.User;
import com.demo.auth.mapper.RoleMapper;
import com.demo.auth.mapper.UserMapper;
import com.demo.auth.mapper.UserRoleMapper;
import com.demo.auth.entity.UserRole;
import com.demo.common.dto.LoginRequest;
import com.demo.common.dto.LoginResponse;
import com.demo.common.util.JwtUtil;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.ldap.core.LdapTemplate;
import org.springframework.ldap.NameNotFoundException;
import org.springframework.ldap.AuthenticationException;
import org.springframework.ldap.CommunicationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final UserRoleMapper userRoleMapper;
    private final JwtUtil jwtUtil;
    private final PasswordEncoder passwordEncoder;
    private final LdapTemplate ldapTemplate;
    private final WebClient webClient;

    @Value("${github.client-id:}")
    private String githubClientId;

    @Value("${github.client-secret:}")
    private String githubClientSecret;

    public AuthService(UserMapper userMapper, RoleMapper roleMapper,
                       UserRoleMapper userRoleMapper,
                       JwtUtil jwtUtil, PasswordEncoder passwordEncoder,
                       LdapTemplate ldapTemplate, WebClient.Builder webClientBuilder) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
        this.jwtUtil = jwtUtil;
        this.passwordEncoder = passwordEncoder;
        this.ldapTemplate = ldapTemplate;
        this.webClient = webClientBuilder.build();
    }

    /**
     * 数据库用户名密码登录
     */
    public LoginResponse loginWithDb(LoginRequest request) {
        User user = userMapper.selectByUsername(request.getUsername());
        if (user == null) {
            throw new RuntimeException("用户不存在: " + request.getUsername());
        }

        if (!user.getEnabled()) {
            throw new RuntimeException("用户已被禁用: " + request.getUsername());
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new RuntimeException("密码错误");
        }

        return buildLoginResponse(user);
    }

    /**
     * LDAP 登录 - 根据用户名自动分配角色
     */
    public LoginResponse loginWithLdap(LoginRequest request) {
        try {
            // 使用完整的 DN 路径
            String baseDn = "ou=users,dc=demo,dc=org";
            String filter = "(uid=" + request.getUsername() + ")";
            log.info("尝试 LDAP 登录，用户名: {}, Base DN: {}, 过滤器: {}", 
                    request.getUsername(), baseDn, filter);
            
            // 先测试 LDAP 连接
            try {
                ldapTemplate.getContextSource().getContext("cn=admin,dc=demo,dc=org", "admin123");
                log.info("LDAP 连接测试成功");
            } catch (Exception e) {
                log.warn("LDAP 管理员连接测试失败: {}", e.getMessage());
            }
            
            ldapTemplate.authenticate(
                    org.springframework.ldap.query.LdapQueryBuilder.query()
                            .base(baseDn)
                            .filter(filter),
                    request.getPassword());

            log.info("LDAP 认证成功，用户名: {}", request.getUsername());
            
            User user = userMapper.selectByUsername(request.getUsername());
            if (user == null) {
                user = createLdapUser(request.getUsername());
            }

            return buildLoginResponse(user);

        } catch (org.springframework.ldap.NameNotFoundException e) {
            log.error("LDAP 对象未找到: {}", e.getMessage(), e);
            throw new RuntimeException("LDAP 登录失败: 用户不存在或LDAP配置错误。请检查LDAP服务器是否已启动并初始化。错误: " + e.getMessage());
        } catch (org.springframework.ldap.AuthenticationException e) {
            log.error("LDAP 认证失败: {}", e.getMessage(), e);
            throw new RuntimeException("LDAP 登录失败: 用户名或密码错误。");
        } catch (org.springframework.ldap.CommunicationException e) {
            log.error("LDAP 连接失败: {}", e.getMessage(), e);
            String errorMsg = e.getMessage();
            if (errorMsg != null && errorMsg.contains("ldap:389")) {
                throw new RuntimeException("LDAP 登录失败: 无法连接到LDAP服务器。请确保：\n" +
                        "1. LDAP容器正在运行: docker-compose up -d ldap\n" +
                        "2. LDAP端口389已映射到主机\n" +
                        "3. Auth-service配置了正确的LDAP URL（在Docker中应使用 'ldap://ldap:389'）\n" +
                        "4. 检查网络连接: docker network ls 和 docker network inspect microservice-demo_demo-network");
            }
            throw new RuntimeException("LDAP 登录失败: 连接错误 - " + e.getMessage());
        } catch (Exception e) {
            log.error("LDAP 登录失败: {}", e.getMessage(), e);
            String errorMsg = e.getMessage();
            if (errorMsg != null && errorMsg.contains("error code 32")) {
                throw new RuntimeException("LDAP 登录失败: LDAP服务器未正确初始化。请执行以下步骤：\n" +
                        "1. 确保LDAP容器正在运行: docker-compose up -d ldap\n" +
                        "2. 检查LDAP容器日志: docker-compose logs ldap\n" +
                        "3. 初始化LDAP数据: docker exec demo-ldap ldapadd -x -H ldap://localhost -D \"cn=admin,dc=demo,dc=org\" -w admin123 -f /tmp/init.ldif\n" +
                        "4. 验证LDAP数据: docker exec demo-ldap ldapsearch -x -H ldap://localhost -b \"dc=demo,dc=org\" -D \"cn=admin,dc=demo,dc=org\" -w admin123");
            }
            throw new RuntimeException("LDAP 登录失败: " + e.getMessage());
        }
    }

    /**
     * GitHub OAuth2 登录 - 用 code 换 access_token，再获取用户信息
     * 文档要求：GitHub 登录后给 EDITOR 角色
     */
    public LoginResponse loginWithGithub(String code) {
        try {
            // 1. 用 code 换取 access_token
            String tokenResponse = webClient.post()
                    .uri("https://github.com/login/oauth/access_token")
                    .header("Accept", "application/json")
                    .bodyValue(Map.of(
                            "client_id", githubClientId,
                            "client_secret", githubClientSecret,
                            "code", code
                    ))
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();

            // 解析 access_token
            String accessToken = extractAccessToken(tokenResponse);
            if (accessToken == null) {
                throw new RuntimeException("GitHub token exchange failed");
            }

            // 2. 用 access_token 获取用户信息
            JsonNode userInfo = webClient.get()
                    .uri("https://api.github.com/user")
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve()
                    .bodyToMono(JsonNode.class)
                    .block();

            String githubLogin = userInfo.get("login").asText();
            String email = userInfo.has("email") && !userInfo.get("email").isNull()
                    ? userInfo.get("email").asText() : null;

            log.info("GitHub OAuth2 登录: login={}, email={}", githubLogin, email);

            // 3. 创建或查找本地用户，给 EDITOR 角色
            User user = userMapper.selectByUsername("github_" + githubLogin);
            if (user == null) {
                user = createGithubUser(githubLogin, email);
            }

            return buildLoginResponse(user);

        } catch (Exception e) {
            log.error("GitHub OAuth2 登录失败: {}", e.getMessage());
            throw new RuntimeException("GitHub OAuth2 认证失败: " + e.getMessage());
        }
    }

    private String extractAccessToken(String response) {
        // 响应格式: {"access_token":"xxx","token_type":"bearer",...}
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            JsonNode node = mapper.readTree(response);
            if (node.has("access_token")) {
                return node.get("access_token").asText();
            }
        } catch (Exception e) {
            log.error("解析 GitHub token 响应失败: {}", e.getMessage());
        }
        return null;
    }

    private LoginResponse buildLoginResponse(User user) {
        // 查询用户的角色
        List<Role> roleList = userRoleMapper.selectRolesByUserId(user.getId());
        List<String> roles = roleList.stream()
                .map(Role::getName)
                .collect(Collectors.toList());

        String token = jwtUtil.generateToken(user.getId(), user.getUsername(), roles);

        LoginResponse response = new LoginResponse();
        response.setToken(token);
        response.setTokenType("Bearer");
        response.setExpiresIn(86400000L);
        response.setUsername(user.getUsername());
        response.setRoles(roles);
        return response;
    }

    /**
     * 创建 LDAP 用户，根据用户名自动分配角色
     * ldap_user_1 -> USER
     * ldap_editor_1 -> EDITOR (含 USER)
     * ldap_adm_1 -> PRODUCT_ADMIN (含 EDITOR + USER)
     */
    private User createLdapUser(String username) {
        User user = new User();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode("ldap_user"));
        user.setProvider("LDAP");
        user.setEnabled(true);
        
        // 保存用户，获取生成的ID
        userMapper.insert(user);
        Long userId = user.getId();
        
        // 根据用户名分配角色
        if (username.contains("adm")) {
            addUserRole(userId, "USER");
            addUserRole(userId, "EDITOR");
            addUserRole(userId, "PRODUCT_ADMIN");
        } else if (username.contains("editor")) {
            addUserRole(userId, "USER");
            addUserRole(userId, "EDITOR");
        } else {
            addUserRole(userId, "USER");
        }
        
        // 重新查询用户，填充角色信息
        return userMapper.selectById(userId);
    }

    /**
     * 创建 GitHub 用户，文档要求给 EDITOR 角色（含 USER）
     */
    private User createGithubUser(String githubUsername, String email) {
        User user = new User();
        user.setUsername("github_" + githubUsername);
        user.setPassword(passwordEncoder.encode("github_user"));
        user.setEmail(email);
        user.setProvider("GITHUB");
        user.setEnabled(true);
        
        // 保存用户，获取生成的ID
        userMapper.insert(user);
        Long userId = user.getId();
        
        // 添加 USER 和 EDITOR 角色
        addUserRole(userId, "USER");
        addUserRole(userId, "EDITOR");
        
        // 重新查询用户，填充角色信息
        return userMapper.selectById(userId);
    }

    /**
     * 为用户添加角色
     */
    private void addUserRole(Long userId, String roleName) {
        Role role = roleMapper.selectByName(roleName);
        if (role == null) {
            throw new RuntimeException("角色不存在: " + roleName);
        }
        UserRole userRole = new UserRole();
        userRole.setUserId(userId);
        userRole.setRoleId(role.getId());
        userRoleMapper.insert(userRole);
    }
}
