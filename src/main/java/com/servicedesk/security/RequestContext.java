package com.servicedesk.security;

import com.servicedesk.exception.GlobalExceptionHandler;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.slf4j.*;
import org.springframework.core.annotation.Order;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestContext extends OncePerRequestFilter {
    private static final Logger LOG=LoggerFactory.getLogger(RequestContext.class);
    private final ObjectMapper mapper;

    public RequestContext(ObjectMapper mapper) { this.mapper=mapper; }

    public static String id() {
        String current=MDC.get("correlationId");
        return current==null ? UUID.randomUUID().toString() : current;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
            throws ServletException, IOException {
        try(var ignored=MDC.putCloseable("correlationId",UUID.randomUUID().toString())) {
            res.setHeader("X-Correlation-ID",id());
            if(req.getContentLengthLong()>65536 || req.getHeader("Transfer-Encoding")!=null) {
                res.setStatus(413);
                res.setContentType("application/json");
                mapper.writeValue(res.getOutputStream(),GlobalExceptionHandler.failure(413,req.getRequestURI(),Map.of()));
                return;
            }
            chain.doFilter(req,res);
            LOG.atInfo().addKeyValue("method",req.getMethod()).addKeyValue("status",res.getStatus())
                    .log("HTTP request");
        }
    }
}
