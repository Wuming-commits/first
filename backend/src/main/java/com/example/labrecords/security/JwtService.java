package com.example.labrecords.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import java.util.Date;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 生成与校验无状态 JWT。密钥来自配置，默认仅用于本地调试，生产环境务必通过
 * LAB_RECORD_JWT_SECRET 注入至少 32 字节的随机值。
 */
@Service
public class JwtService {
  private final SecretKey key;
  private final long expirationMillis;

  public JwtService(
      @Value("${lab-records.jwt.secret}") String secret,
      @Value("${lab-records.jwt.expiration-ms:86400000}") long expirationMillis) {
    this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    this.expirationMillis = expirationMillis;
  }

  public String generate(String username, String role) {
    long now = System.currentTimeMillis();
    return Jwts.builder()
        .subject(username)
        .claim("role", role)
        .issuedAt(new Date(now))
        .expiration(new Date(now + expirationMillis))
        .signWith(key)
        .compact();
  }

  public String parseUsername(String token) {
    return Jwts.parser()
        .verifyWith(key)
        .build()
        .parseSignedClaims(token)
        .getPayload()
        .getSubject();
  }

  public String parseRole(String token) {
    return Jwts.parser()
        .verifyWith(key)
        .build()
        .parseSignedClaims(token)
        .getPayload()
        .get("role", String.class);
  }
}
