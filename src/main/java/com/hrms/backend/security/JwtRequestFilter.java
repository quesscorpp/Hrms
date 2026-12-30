package com.hrms.backend.security;

import com.hrms.backend.service.TokenBlacklistService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class JwtRequestFilter extends OncePerRequestFilter {

    private static final long CACHE_TTL_MS = 60_000L;

    private record CachedEntry<T>(T value, long expiresAt) {
        boolean isValid() {
            return System.currentTimeMillis() < expiresAt;
        }
    }

    // Only cache confirmed blacklisted (true) tokens so logout revocation takes effect immediately
    private final Map<String, CachedEntry<Boolean>> blacklistCache = new ConcurrentHashMap<>();
    private final Map<String, CachedEntry<UserDetails>> userCache = new ConcurrentHashMap<>();

    private final JwtUtil jwtUtil;
    private final UserDetailsService userDetailsService;
    private final TokenBlacklistService tokenBlacklistService;

    public JwtRequestFilter(JwtUtil jwtUtil, @Lazy UserDetailsService userDetailsService, TokenBlacklistService tokenBlacklistService) {
        this.jwtUtil = jwtUtil;
        this.userDetailsService = userDetailsService;
        this.tokenBlacklistService = tokenBlacklistService;
    }

    private boolean isBlacklisted(String jwt) {
        CachedEntry<Boolean> cached = blacklistCache.get(jwt);
        if (cached != null && cached.isValid() && Boolean.TRUE.equals(cached.value())) {
            return true;
        }
        boolean blacklisted = tokenBlacklistService.isTokenBlacklisted(jwt);
        if (blacklisted) {
            blacklistCache.put(jwt, new CachedEntry<>(true, System.currentTimeMillis() + CACHE_TTL_MS));
        }
        return blacklisted;
    }

    private UserDetails loadUserCached(String username) {
        CachedEntry<UserDetails> cached = userCache.get(username);
        if (cached != null && cached.isValid()) {
            return cached.value();
        }
        UserDetails userDetails = this.userDetailsService.loadUserByUsername(username);
        userCache.put(username, new CachedEntry<>(userDetails, System.currentTimeMillis() + CACHE_TTL_MS));
        return userDetails;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        final String authorizationHeader = request.getHeader("Authorization");

        String username = null;
        String jwt = null;

        if (authorizationHeader != null && authorizationHeader.startsWith("Bearer ")) {
            jwt = authorizationHeader.substring(7).trim();

            if (isBlacklisted(jwt)) {
                String origin = request.getHeader("Origin");
                if (origin != null && response.getHeader("Access-Control-Allow-Origin") == null) {
                    response.setHeader("Access-Control-Allow-Origin", origin);
                }
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json");
                response.getWriter().write("{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Session has been logged out. Please log in again.\"}");
                return;
            }

            try {
                username = jwtUtil.extractUsername(jwt);
            } catch (JwtException e) {
                System.out.println("Invalid JWT Token: " + e.getMessage());
            }
        }

        if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            UserDetails userDetails = loadUserCached(username);

            if (jwtUtil.validateToken(jwt, userDetails)) {
                UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                        userDetails, null, userDetails.getAuthorities());

                authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authToken);
            }
        }

        chain.doFilter(request, response);
    }
}