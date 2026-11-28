package com.video_streaming.project_video.Filter;

import com.video_streaming.project_video.Entity.ApiKey;
import com.video_streaming.project_video.Enums.ApiKeyScope;
import com.video_streaming.project_video.Service.ApiKeyService;
import com.video_streaming.project_video.ServiceImplementation.ApiKeyServiceImpl;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Authenticates personal API keys ("Authorization: Bearer bzk_...") on /api/mcp only.
 * Runs before FirebaseTokenFilter; on success the principal is the key owner's uid,
 * with one SCOPE_* authority per granted scope plus AUTH_API_KEY.
 */
@Component
@RequiredArgsConstructor
public class ApiKeyAuthFilter extends OncePerRequestFilter {

    public static final String API_KEY_AUTHORITY = "AUTH_API_KEY";
    private static final Logger logger = LoggerFactory.getLogger(ApiKeyAuthFilter.class);

    private final ApiKeyService apiKeyService;

    public static boolean isMcpPath(HttpServletRequest request) {
        String path = request.getServletPath();
        return "/api/mcp".equals(path) || path.startsWith("/api/mcp/");
    }

    public static Optional<String> bearerToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            return Optional.empty();
        }
        String token = header.substring("Bearer ".length()).trim();
        return token.isEmpty() ? Optional.empty() : Optional.of(token);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "OPTIONS".equalsIgnoreCase(request.getMethod())
                || !isMcpPath(request)
                || bearerToken(request).filter(ApiKeyService::looksLikeApiKey).isEmpty();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String rawKey = bearerToken(request).orElseThrow();
        Optional<ApiKey> key = apiKeyService.authenticate(rawKey);
        if (key.isEmpty()) {
            logger.warn("Rejected invalid, revoked or expired API key on {}", request.getServletPath());
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Invalid, revoked or expired API key\"}");
            return;
        }

        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority(API_KEY_AUTHORITY));
        for (ApiKeyScope scope : ApiKeyServiceImpl.parseScopes(key.get().getScopes())) {
            authorities.add(new SimpleGrantedAuthority(scope.authority()));
        }
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(key.get().getUserId(), null, authorities));

        filterChain.doFilter(request, response);
    }
}
