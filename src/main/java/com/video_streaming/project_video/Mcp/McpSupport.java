package com.video_streaming.project_video.Mcp;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shared helpers for MCP tools: bounded paging and compact page serialization.
 */
final class McpSupport {

    static final int DEFAULT_PAGE_SIZE = 10;
    static final int MAX_PAGE_SIZE = 25;

    private McpSupport() {
    }

    static Pageable pageable(Integer page, Integer size) {
        return PageRequest.of(safePage(page), safeSize(size));
    }

    static Pageable pageable(Integer page, Integer size, Sort sort) {
        return PageRequest.of(safePage(page), safeSize(size), sort);
    }

    static Map<String, Object> page(Page<?> page) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", page.getContent());
        result.put("page", page.getNumber());
        result.put("size", page.getSize());
        result.put("totalItems", page.getTotalElements());
        result.put("totalPages", page.getTotalPages());
        result.put("hasNext", page.hasNext());
        return result;
    }

    private static int safePage(Integer page) {
        return page == null || page < 0 ? 0 : page;
    }

    private static int safeSize(Integer size) {
        if (size == null || size < 1) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }
}
