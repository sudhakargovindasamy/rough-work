package com.universaldatabasegateway.security;

import com.universaldatabasegateway.model.Role;
import com.universaldatabasegateway.model.User;
import com.universaldatabasegateway.repository.RevokedTokenRepository;
import com.universaldatabasegateway.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String AUTH_COOKIE_NAME = "UDG_TOKEN";

    private final JwtTokenService jwtTokenService;
    private final UserRepository userRepository;
    private final RevokedTokenRepository revokedTokenRepository;

    public JwtAuthenticationFilter(JwtTokenService jwtTokenService,
                                   UserRepository userRepository,
                                   RevokedTokenRepository revokedTokenRepository) {
        this.jwtTokenService = jwtTokenService;
        this.userRepository = userRepository;
        this.revokedTokenRepository = revokedTokenRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String token = resolveToken(request);
        if (token != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            try {
                Jwt jwt = jwtTokenService.decodeAndValidate(token);
                String jti = jwt.getId();
                if (jti != null && !revokedTokenRepository.existsByJti(jti)) {
                    UUID userId = UUID.fromString(jwt.getSubject());
                    Object tvClaim = jwt.getClaim("tv");
                    Integer tokenVersion = (tvClaim instanceof Number n) ? n.intValue() : null;
                    User user = userRepository.findById(userId).orElse(null);
                    if (user != null && user.isEnabled() && !user.isLocked()
                            && user.getTenant().isActive()
                            && tokenVersion != null
                            && user.getTokenVersion() == tokenVersion) {
                        Set<String> roleNames = user.getRoles().stream()
                                .map(Role::getName)
                                .collect(Collectors.toSet());
                        var authorities = roleNames.stream()
                                .map(SimpleGrantedAuthority::new)
                                .toList();
                        AuthenticatedUser principal = new AuthenticatedUser(
                                user.getId(),
                                user.getTenant().getId(),
                                user.getTenant().getName(),
                                user.getUsername(),
                                user.getEmail(),
                                user.getFullName(),
                                roleNames,
                                jti
                        );
                        var auth = new UsernamePasswordAuthenticationToken(principal, null, authorities);
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    }
                }
            } catch (JwtException | IllegalArgumentException ex) {
                // Invalid/expired token: leave unauthenticated; SecurityFilterChain rejects protected routes
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }

    public static String resolveToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String bearer = header.substring(7).trim();
            if (!bearer.isEmpty()) {
                return bearer;
            }
        }
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie c : cookies) {
                if (AUTH_COOKIE_NAME.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) {
                    return c.getValue();
                }
            }
        }
        return null;
    }
}
