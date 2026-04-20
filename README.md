# 微服务 Demo 项目

基于 **Spring Cloud 2023.0.1 + Spring Boot 3.2.5 + Nacos** 构建的微服务 Demo。
## 技术栈

- **Java 17**
- **Spring Boot 3.2.5**
- **Spring Cloud 2023.0.1**
- **Spring Cloud Alibaba 2023.0.1.0** (Nacos)
- **Spring Cloud Gateway** (API 网关)
- **MySQL 8.0**
- **OpenLDAP** (LDAP 认证)
- **Docker Compose** (容器编排)

## 服务列表

| 服务 | 端口 | 说明 |
|------|------|------|
| Gateway | 7573 | API 网关，唯一对外开放端口 |
| Auth Service | 8081 | UAA 认证服务 |
| Product Service | 8082 | 产品服务 |
| Nacos | 8848 | 服务发现 + 配置中心 |
| MySQL | 3306 | 数据库 |
| OpenLDAP | 389 | LDAP 认证 |

## 快速启动

### 前提条件

- Docker & Docker Compose 已安装
- 至少 4GB 可用内存

### 一键启动

```bash
docker-compose up -d --build
# 所有服务启动完成（约 2-3 分钟）
```
## API 使用指南

登录URL: `http://localhost:7573`

### 1. 数据库登录 (DB Auth)

```bash
# 登录
curl -X POST http://localhost:7573/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"user_1","password":"user_1"}'

# admin  → 角色: USER, EDITOR, PRODUCT_ADMIN
# editor → 角色: USER, EDITOR
# user   → 角色: USER
```
响应示例：
```
{
  "code": 200,
  "message": "登录成功",
  "data": {
    "token": "eyJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJ1c2VyXzEiLCJ1c2VySWQiOjEsInJvbGVzIjpbXSwiaWF0IjoxNzc2NjgyNjQ4LCJleHAiOjE3NzY3NjkwNDh9.K_32lUzKXM9PskPYzCIIRPQOEtyim8ugSbwSFsC7ApD48hmM4ewX_HwX6At4cm4OlghbuLN3IL99O0z5SDCNgg",
    "tokenType": "Bearer",
    "expiresIn": 86400000,
    "username": "user_1",
  }
}
```

### 2. LDAP 登录

```bash
curl -X POST http://localhost:7573/auth/ldap/login \
  -H "Content-Type: application/json" \
  -d '{"username":"ldap_user","password":"ldap_password"}'
```

### 3. GitHub OAuth2 登录
先配置 GitHub OAuth2
1. 在 GitHub 上创建 OAuth App: https://github.com/settings/developers
2. 设置回调 URL: `http://localhost:7573/auth/github/callback`
3. 获取 Client ID 和 Client Secret
4. 修改 `.env` 文件：（文件有直达地址以及地址的填写案例）（防泄露凭证，幸苦麻烦生成一下凭证，谢谢）
```bash
# 获取 GitHub 授权 URL
curl http://localhost:7573/auth/github/login

# 在浏览器中访问返回的 URL 进行授权
# 授权成功后会自动跳转并返回 JWT Token
```

### 4. 产品 API（需要 JWT Token）

```bash
# 通过登录获取到 token
curl -X POST http://localhost:7573/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"adm_1","password":"adm_1"}'

# 获取 Token（替换为实际 token）
"true_token"
例子：TOKEN=eyJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJhZG1fMSIsInVzZXJJZCI6Mywicm9sZXMiOltdLCJpYXQiOjE3NzY2OTIyNTUsImV4cCI6MTc3Njc3ODY1NX0.C9Y9OPTEBUiSYlz1lZQ6a17VVobmWgw7aJN8LM1HpRQSNV-uwxRtjvZMX0KQ7RtPnpz6F6dC9kgUMnAdUPhYxQ
# 添加产品（EDITOR 及以上角色）（记得替换TOken）
curl -X POST http://localhost:7573/api/products \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name":"新手机","description":"智能手机","price":3999,"stock":50}'

# 修改产品（EDITOR 及以上角色）（记得替换TOken）
curl -X PUT http://localhost:7573/api/products/1 \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name":"更新后的手机","price":3599}'

# 删除产品（EDITOR 及以上角色）（记得替换TOken）
curl -X DELETE http://localhost:7573/api/products/1 \
  -H "Authorization: Bearer $TOKEN"
```
## 默认测试账号

| 用户名      | 密码 | 角色 |
|----------|------|------|
| adm_1    | adm_1 | USER, EDITOR, PRODUCT_ADMIN |
| editor_1 | editor_1 | USER, EDITOR |
| user_1   | user_1 | USER |

# 启动
```bash
docker-compose up -d
```