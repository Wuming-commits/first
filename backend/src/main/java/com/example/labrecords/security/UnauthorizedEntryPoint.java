package com.example.labrecords.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * 无状态 JWT 场景下，当请求未携带凭证或携带的 Token 已过期/无效时，返回 401（而非
 * Spring Security 默认的 403），以便前端拦截器清除登录态并跳转到登录页。
 *
 * <p>说明：已登录（携带有效 Token）但权限不足的情况由 AccessDeniedHandler 继续返回 403，
 * 本入口点只负责“未认证/认证失败”的入口处理，不改动既有的角色/权限模型。
 */
@Component
public class UnauthorizedEntryPoint implements AuthenticationEntryPoint {

  private final ObjectMapper objectMapper;

  public UnauthorizedEntryPoint(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  @Override
  public void commence(
      HttpServletRequest request,
      HttpServletResponse response,
      AuthenticationException authException) throws IOException {
    response.setContentType("application/json;charset=UTF-8");
    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);

    Map<String, Object> body = new LinkedHashMap<>();
    body.put("timestamp", Instant.now());
    body.put("status", HttpServletResponse.SC_UNAUTHORIZED);
    body.put("error", "Unauthorized");
    body.put("message", "Authentication required");
    response.getWriter().write(objectMapper.writeValueAsString(body));
  }
}
