package com.eventmanagment.web;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Standard Jakarta Servlet listener demonstrating {@link ServletContextListener} and
 * {@link HttpSessionListener} lifecycle callbacks.
 */
@WebListener
public class AppLifecycleListener implements ServletContextListener, HttpSessionListener {

    private static final Logger log = LoggerFactory.getLogger(AppLifecycleListener.class);

    public static final String ATTR_START_TIME = "app.startTime";
    public static final String ATTR_ACTIVE_SESSIONS = "app.activeSessions";
    public static final String ATTR_TOTAL_REQUESTS = "app.totalRequests";
    public static final String ATTR_ENDPOINT_HITS = "app.endpointHits";

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        ServletContext context = sce.getServletContext();
        context.setAttribute(ATTR_START_TIME, Instant.now());
        context.setAttribute(ATTR_ACTIVE_SESSIONS, new AtomicInteger(0));
        context.setAttribute(ATTR_TOTAL_REQUESTS, new AtomicLong(0));
        context.setAttribute(ATTR_ENDPOINT_HITS, new ConcurrentHashMap<String, AtomicLong>());
        log.info("ServletContext initialized for contextPath='{}'", context.getContextPath());
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        ServletContext context = sce.getServletContext();
        Object totalRequests = context.getAttribute(ATTR_TOTAL_REQUESTS);
        log.info("ServletContext destroyed. Total HTTP requests tracked: {}", totalRequests);
    }

    @Override
    public void sessionCreated(HttpSessionEvent se) {
        ServletContext context = se.getSession().getServletContext();
        AtomicInteger active = (AtomicInteger) context.getAttribute(ATTR_ACTIVE_SESSIONS);
        if (active != null) {
            int count = active.incrementAndGet();
            log.debug("HTTP session created ({}). Active sessions: {}", se.getSession().getId(), count);
        }
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent se) {
        ServletContext context = se.getSession().getServletContext();
        AtomicInteger active = (AtomicInteger) context.getAttribute(ATTR_ACTIVE_SESSIONS);
        if (active != null) {
            int count = active.updateAndGet(current -> Math.max(0, current - 1));
            log.debug("HTTP session destroyed ({}). Active sessions: {}", se.getSession().getId(), count);
        }
    }
}
