package com.example.labrecords.api;

import com.example.labrecords.domain.UserAccount;
import com.example.labrecords.dto.LoginRequest;
import com.example.labrecords.repository.UserAccountRepository;
import com.example.labrecords.security.JwtService;
import com.example.labrecords.service.ApiMapper;
import com.example.labrecords.service.AuditService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class AuthController {
  private final AuthenticationManager authenticationManager;
  private final JwtService jwtService;
  private final ApiMapper mapper;
  private final AuditService auditService;
  private final UserAccountRepository userAccountRepository;

  public AuthController(
      AuthenticationManager authenticationManager,
      JwtService jwtService,
      ApiMapper mapper,
      AuditService auditService,
      UserAccountRepository userAccountRepository) {
    this.authenticationManager = authenticationManager;
    this.jwtService = jwtService;
    this.mapper = mapper;
    this.auditService = auditService;
    this.userAccountRepository = userAccountRepository;
  }

  @PostMapping("/login")
  public Map<String, Object> login(@RequestBody LoginRequest request) {
    Authentication authentication = authenticationManager.authenticate(
        new UsernamePasswordAuthenticationToken(request.username(), request.password()));
    UserDetails details = (UserDetails) authentication.getPrincipal();
    String role = details.getAuthorities().stream().findFirst()
        .map(authority -> authority.getAuthority().replace("ROLE_", ""))
        .orElse("TESTER");
    String token = jwtService.generate(details.getUsername(), role);

    UserAccount user = userAccountRepository.findByUsername(details.getUsername()).orElseThrow();
    auditService.record(user.getUsername(), "USER_LOGIN", "userAccount", user.getId(), Map.of());

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("token", token);
    response.put("user", mapper.user(user));
    return response;
  }
}
