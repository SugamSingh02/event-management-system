package com.eventmanagment.web;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Standard Jakarta Servlet {@link Filter} that instruments API and Servlet requests
 * with correlation IDs, lifecycle metrics, and latency logging.
 */
@WebFilter(
        filterName = "requestLifecycleFilter",
        urlPatterns = {"/api/*", "/servlets/*"}
)
public class RequestLifecycleFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(RequestLifecycleFilter.class);
    private static final Pattern SAFE_REQUEST_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");
    private static final int MAX_TRACKED_ENDPOINTS = 500;

    private FilterConfig filterConfig;
    private final AtomicLong filteredCount = new AtomicLong(0);

    @Override
    public void init(FilterConfig filterConfig) {
        this.filterConfig = filterConfig;
        log.info("Initialized Servlet Filter: {}", filterConfig.getFilterName());
    }

    @Override
    @SuppressWarnings("unchecked")
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        long startNanos = System.nanoTime();
        String requestId = UUID.randomUUID().toString().substring(0, 8);

        if (request instanceof HttpServletRequest httpReq && response instanceof HttpServletResponse httpResp) {
            String existingId = httpReq.getHeader("X-Request-Id");
            if (existingId != null) {
                String candidate = existingId.trim();
                if (SAFE_REQUEST_ID.matcher(candidate).matches()) {
                    requestId = candidate;
                }
            }

            httpResp.setHeader("X-Request-Id", requestId);
            httpResp.setHeader("X-Servlet-Filter",
                    filterConfig != null ? filterConfig.getFilterName() : "requestLifecycleFilter");

            ServletContext context = httpReq.getServletContext();
            if (context != null) {
                AtomicLong totalRequests = (AtomicLong) context.getAttribute(AppLifecycleListener.ATTR_TOTAL_REQUESTS);
                if (totalRequests != null) {
                    totalRequests.incrementAndGet();
                }

                ConcurrentHashMap<String, AtomicLong> endpointHits =
                        (ConcurrentHashMap<String, AtomicLong>) context.getAttribute(AppLifecycleListener.ATTR_ENDPOINT_HITS);
                if (endpointHits != null) {
                    String key = httpReq.getMethod() + " " + httpReq.getRequestURI();
                    AtomicLong hitCounter = endpointHits.get(key);
                    if (hitCounter == null && endpointHits.size() < MAX_TRACKED_ENDPOINTS) {
                        hitCounter = endpointHits.computeIfAbsent(key, ignored -> new AtomicLong(0));
                    }
                    if (hitCounter != null) {
                        hitCounter.incrementAndGet();
                    }
                }
            }
        }

        filteredCount.incrementAndGet();

        try {
            chain.doFilter(request, response);
        } finally {
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            if (request instanceof HttpServletRequest httpReq && response instanceof HttpServletResponse httpResp) {
                if (!httpResp.isCommitted()) {
                    httpResp.setHeader("X-Response-Time-Ms", String.valueOf(elapsedMs));
                }
                log.debug("[req={}] {} {} -> {} ({} ms)",
                        requestId, httpReq.getMethod(), httpReq.getRequestURI(), httpResp.getStatus(), elapsedMs);
            }
        }
    }

    @Override
    public void destroy() {
        log.info("Destroyed Servlet Filter: {} (total requests processed={})",
                filterConfig != null ? filterConfig.getFilterName() : "requestLifecycleFilter",
                filteredCount.get());
        this.filterConfig = null;
    }

    public long getFilteredCount() {
        return filteredCount.get();
    }
}
