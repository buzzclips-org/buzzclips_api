package com.video_streaming.project_video.Enums;

/**
 * Permissions an API key can carry. Firebase-token sessions implicitly have all of them.
 */
public enum ApiKeyScope {
    /** Read tools: search, browse, view own playlists/analytics. */
    READ,
    /** Write tools: comments, likes, playlists, video metadata edits. */
    WRITE,
    /** Video upload tools. */
    UPLOAD;

    public String authority() {
        return "SCOPE_" + name();
    }
}
