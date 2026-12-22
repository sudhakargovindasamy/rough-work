package com.universaldatabasegateway.controller;

import com.universaldatabasegateway.dto.AuthDtos.*;
import com.universaldatabasegateway.security.AuthenticatedUser;
import com.universaldatabasegateway.security.JwtAuthenticationFilter;
import com.universaldatabasegateway.service.AuthService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request,
                                               HttpServletRequest httpRequest,
                                               HttpServletResponse httpResponse) {
        LoginResponse response = authService.login(request, httpRequest);
        // Also set HttpOnly cookie for defense-in-depth session support
        Cookie cookie = new Cookie(JwtAuthenticationFilter.AUTH_COOKIE_NAME, response.token());
        cookie.setHttpOnly(true);
        cookie.setPath("/");
        cookie.setSecure(httpRequest.isSecure());
        cookie.setAttribute("SameSite", "Strict");
        httpResponse.addCookie(cookie);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(HttpServletRequest httpRequest,
                                                      HttpServletResponse httpResponse,
                                                      @AuthenticationPrincipal AuthenticatedUser actor) {
        String token = JwtAuthenticationFilter.resolveToken(httpRequest);
        authService.logout(token, actor);

        Cookie clear = new Cookie(JwtAuthenticationFilter.AUTH_COOKIE_NAME, "");
        clear.setHttpOnly(true);
        clear.setPath("/");
        clear.setMaxAge(0);
        clear.setSecure(httpRequest.isSecure());
        clear.setAttribute("SameSite", "Strict");
        httpResponse.addCookie(clear);

        return ResponseEntity.ok(Map.of("message", "Logged out successfully."));
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileDto> me(@AuthenticationPrincipal AuthenticatedUser actor) {
        return ResponseEntity.ok(authService.me(actor));
    }
}
