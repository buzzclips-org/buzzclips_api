package com.video_streaming.project_video.Mcp;

import com.video_streaming.project_video.Enums.ApiKeyScope;
import com.video_streaming.project_video.Filter.ApiKeyAuthFilter;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Scope checks for MCP tools. Calls authenticated with a personal API key must carry the
 * matching SCOPE_* authority; Firebase-token sessions are full user sessions and always pass.
 */
public final class McpScopes {

    private McpScopes() {
    }

    public static void require(ApiKeyScope scope) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return; // no API key in play; authenticated tools still enforce sign-in via SecurityUtils
        }
        boolean isApiKey = auth.getAuthorities().stream()
                .anyMatch(a -> ApiKeyAuthFilter.API_KEY_AUTHORITY.equals(a.getAuthority()));
        if (!isApiKey) {
            return;
        }
        boolean granted = auth.getAuthorities().stream()
                .anyMatch(a -> scope.authority().equals(a.getAuthority()));
        if (!granted) {
            throw new AccessDeniedException("API key lacks the " + scope.name() + " scope");
        }
    }
}
