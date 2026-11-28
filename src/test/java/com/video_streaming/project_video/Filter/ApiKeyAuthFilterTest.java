package com.video_streaming.project_video.Filter;

import com.video_streaming.project_video.Entity.ApiKey;
import com.video_streaming.project_video.Service.ApiKeyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ApiKeyAuthFilterTest {

    private final ApiKeyService apiKeyService = mock(ApiKeyService.class);
    private final ApiKeyAuthFilter filter = new ApiKeyAuthFilter(apiKeyService);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private static MockHttpServletRequest request(String path, String token) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", path);
        req.setServletPath(path);
        if (token != null) {
            req.addHeader("Authorization", "Bearer " + token);
        }
        return req;
    }

    @Test
    void validKeyOnMcpAuthenticatesOwnerWithScopes() throws Exception {
        when(apiKeyService.authenticate("bzk_good")).thenReturn(Optional.of(ApiKey.builder()
                .userId("u1").scopes("READ,UPLOAD").expiresAt(Instant.now().plusSeconds(60)).build()));
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request("/api/mcp", "bzk_good"), new MockHttpServletResponse(), chain);

        assertNotNull(chain.getRequest(), "request should continue down the chain");
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertEquals("u1", auth.getPrincipal());
        Set<String> authorities = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
        assertEquals(Set.of("AUTH_API_KEY", "SCOPE_READ", "SCOPE_UPLOAD"), authorities);
    }

    @Test
    void invalidKeyOnMcpIsRejected() throws Exception {
        when(apiKeyService.authenticate("bzk_bad")).thenReturn(Optional.empty());
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request("/api/mcp", "bzk_bad"), response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void ignoresFirebaseTokensAndNonMcpPaths() throws Exception {
        filter.doFilter(request("/api/mcp", "eyJhbGciOiJSUzI1NiJ9.firebase"), new MockHttpServletResponse(), new MockFilterChain());
        filter.doFilter(request("/api/keys", "bzk_good"), new MockHttpServletResponse(), new MockFilterChain());
        verifyNoInteractions(apiKeyService);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void firebaseFilterRejectsApiKeysOutsideMcp() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new FirebaseTokenFilter().doFilter(request("/api/vid/search", "bzk_good"), response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }
}
