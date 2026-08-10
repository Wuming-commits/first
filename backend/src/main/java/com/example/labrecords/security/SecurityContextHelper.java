package com.example.labrecords.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 在服务层统一取当前登录用户名，避免前端伪造 operator / reviewer。
 */
public final class SecurityContextHelper {
  private SecurityContextHelper() {
  }

  public static String currentUsername() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null || !authentication.isAuthenticated()) {
      return "anonymous";
    }
    return authentication.getName();
  }
}
