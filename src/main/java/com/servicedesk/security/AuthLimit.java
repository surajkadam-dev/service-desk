package com.servicedesk.security;

import java.util.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;
import com.servicedesk.exception.GlobalExceptionHandler;

@Component
public class AuthLimit extends OncePerRequestFilter {
    private final ObjectMapper mapper;
    private final Map<String,Integer> counts = new HashMap<>();
    private long minute;

    public AuthLimit(ObjectMapper mapper) { this.mapper = mapper; }

    private synchronized boolean allowed(String address) {
        long now = System.currentTimeMillis() / 60000;
        if (minute != now) {
            counts.clear();
            minute = now;
        }
        if (counts.size() >= 10000 && !counts.containsKey(address)) return false;
        return counts.merge(address, 1, Integer::sum) <= 30;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if ("POST".equals(req.getMethod()) && (req.getServletPath().startsWith("/api/auth/")
                || req.getRequestURI().startsWith("/api/auth/")) && !allowed(req.getRemoteAddr())) {
            res.setStatus(429);
            res.setContentType("application/json");
            mapper.writeValue(res.getOutputStream(), GlobalExceptionHandler.failure(429, req.getRequestURI(), Map.of()));
            return;
        }
        chain.doFilter(req, res);
    }
}

