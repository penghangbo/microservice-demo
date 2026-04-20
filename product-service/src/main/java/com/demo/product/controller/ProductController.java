package com.demo.product.controller;

import com.demo.common.dto.ApiResponse;
import com.demo.product.entity.Product;
import com.demo.product.mapper.ProductMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/products")
@Transactional
public class ProductController {

    @Autowired
    private ProductMapper productMapper;

    /**
     * 添加产品 - 需要 EDITOR 角色
     */
    @PostMapping
    public ApiResponse<Product> addProduct(@RequestBody Map<String, String> body, HttpServletRequest request) {
        requireAnyRole(request, "EDITOR", "PRODUCT_ADMIN");
        Product product = new Product();
        product.setName(body.get("name"));
        productMapper.insert(product);
        return ApiResponse.success("产品创建成功", product);
    }

    /**
     * 修改产品 - 需要 EDITOR 角色
     */
    @PutMapping("/{id}")
    public ApiResponse<Product> updateProduct(@PathVariable Long id, @RequestBody Map<String, String> body, HttpServletRequest request) {
        requireAnyRole(request, "EDITOR", "PRODUCT_ADMIN");
        Product product = productMapper.selectById(id);
        if (product == null) {
            throw new RuntimeException("产品不存在: " + id);
        }
        if (body.containsKey("name")) {
            product.setName(body.get("name"));
        }
        productMapper.updateById(product);
        return ApiResponse.success("产品更新成功", product);
    }

    /**
     * 删除产品 - 需要 EDITOR 角色
     */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> deleteProduct(@PathVariable Long id, HttpServletRequest request) {
        requireAnyRole(request, "EDITOR", "PRODUCT_ADMIN");
        Product product = productMapper.selectById(id);
        if (product == null) {
            throw new RuntimeException("产品不存在: " + id);
        }
        productMapper.deleteById(id);
        return ApiResponse.success("产品删除成功", null);
    }

    /**
     * 从 Gateway 转发的 header 中获取角色并检查权限
     */
    private void requireAnyRole(HttpServletRequest request, String... requiredRoles) {
        String rolesHeader = request.getHeader("X-Roles");
        if (rolesHeader == null) {
            throw new UnauthorizedException("未认证");
        }
        for (String role : requiredRoles) {
            for (String userRole : rolesHeader.split(",")) {
                if (userRole.trim().equals(role)) {
                    return;
                }
            }
        }
        throw new UnauthorizedException("权限不足，需要以下角色之一: " + String.join(", ", requiredRoles));
    }

    @ExceptionHandler(UnauthorizedException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public ApiResponse<Void> handleUnauthorized(UnauthorizedException e) {
        return ApiResponse.error(401, e.getMessage());
    }

    @ExceptionHandler(RuntimeException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleRuntimeException(RuntimeException e) {
        return ApiResponse.error(400, e.getMessage());
    }

    private static class UnauthorizedException extends RuntimeException {
        public UnauthorizedException(String message) { super(message); }
    }
}
