package com.eventmanagment.web;

import com.eventmanagment.dao.EventAnalyticsDao;
import com.eventmanagment.dto.EventAnalyticsReport;
import com.eventmanagment.dto.EventOccupancyMetric;
import com.eventmanagment.entity.User;
import com.eventmanagment.model.UserRole;
import com.eventmanagment.repository.UserRepository;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebInitParam;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Standard Jakarta {@link HttpServlet} demonstrating full Servlet lifecycle methods
 * ({@code init}, {@code service}, {@code doGet}, {@code doPost}, {@code destroy}),
 * {@link ServletConfig} init parameters, {@link ServletContext} metrics, and {@link HttpSession} state,
 * backed directly by {@link EventAnalyticsDao} (JDBC).
 */
@WebServlet(
        name = "eventReportServlet",
        urlPatterns = "/servlets/event-report",
        initParams = {
                @WebInitParam(name = "reportTitle", value = "EventFlow Live JDBC Report"),
                @WebInitParam(name = "defaultFormat", value = "json")
        }
)
public class EventReportServlet extends HttpServlet {

    private static final Logger log = LoggerFactory.getLogger(EventReportServlet.class);
    public static final String SESSION_LAST_GENERATED_AT = "servlet.lastReportGeneratedAt";

    private EventAnalyticsDao eventAnalyticsDao;
    private UserRepository userRepository;
    private JsonMapper jsonMapper;

    private String reportTitle = "EventFlow Live JDBC Report";
    private String defaultFormat = "json";
    private Instant initializedAt;
    private final AtomicLong invocationCount = new AtomicLong(0);

    public EventReportServlet() {
    }

    /**
     * Constructor for direct unit testing without a full Servlet container.
     */
    public EventReportServlet(EventAnalyticsDao eventAnalyticsDao, UserRepository userRepository, JsonMapper jsonMapper) {
        this.eventAnalyticsDao = eventAnalyticsDao;
        this.userRepository = userRepository;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void init(ServletConfig config) throws ServletException {
        super.init(config);
        this.initializedAt = Instant.now();

        String configuredTitle = config.getInitParameter("reportTitle");
        if (configuredTitle != null && !configuredTitle.isBlank()) {
            this.reportTitle = configuredTitle;
        }

        String configuredFormat = config.getInitParameter("defaultFormat");
        if (configuredFormat != null && !configuredFormat.isBlank()) {
            this.defaultFormat = configuredFormat;
        }

        ServletContext servletContext = config.getServletContext();
        if (servletContext != null && (this.eventAnalyticsDao == null || this.userRepository == null)) {
            WebApplicationContext wac = WebApplicationContextUtils.getWebApplicationContext(servletContext);
            if (wac != null) {
                this.eventAnalyticsDao = wac.getBean(EventAnalyticsDao.class);
                this.userRepository = wac.getBean(UserRepository.class);
                this.jsonMapper = wac.getBean(JsonMapper.class);
            }
        }

        if (this.jsonMapper == null) {
            this.jsonMapper = JsonMapper.builder().build();
        }

        log.info("EventReportServlet initialized (title='{}', defaultFormat='{}')", reportTitle, defaultFormat);
    }

    @Override
    protected void service(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        long hits = invocationCount.incrementAndGet();
        resp.setHeader("X-Servlet-Name", getServletName() != null ? getServletName() : "eventReportServlet");
        resp.setHeader("X-Servlet-Invocations", String.valueOf(hits));
        super.service(req, resp);
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        Optional<User> currentUserOpt = resolveAuthorizedUser();
        if (currentUserOpt.isEmpty()) {
            writeError(resp, HttpServletResponse.SC_FORBIDDEN, "Access denied: ADMIN or ORGANIZER role required");
            return;
        }

        User currentUser = currentUserOpt.get();
        UserRole role = UserRole.fromString(currentUser.getRole());
        Long organizerScope = role == UserRole.ADMIN ? null : currentUser.getId();

        EventAnalyticsReport report = eventAnalyticsDao.generateAnalyticsReport(organizerScope);
        String format = req.getParameter("format");
        if (format == null || format.isBlank()) {
            format = defaultFormat;
        }

        HttpSession session = req.getSession(false);
        if (session != null) {
            session.setAttribute(SESSION_LAST_GENERATED_AT, Instant.now().toString());
        }

        if ("csv".equalsIgnoreCase(format)) {
            writeCsvReport(resp, report);
        } else {
            writeJsonReport(req, resp, report, session);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        Optional<User> currentUserOpt = resolveAuthorizedUser();
        if (currentUserOpt.isEmpty()) {
            writeError(resp, HttpServletResponse.SC_FORBIDDEN, "Access denied: ADMIN or ORGANIZER role required");
            return;
        }

        User currentUser = currentUserOpt.get();
        UserRole role = UserRole.fromString(currentUser.getRole());
        Long organizerScope = role == UserRole.ADMIN ? null : currentUser.getId();

        EventAnalyticsReport report = eventAnalyticsDao.generateAnalyticsReport(organizerScope);
        String generatedAt = Instant.now().toString();

        HttpSession session = req.getSession(true);
        session.setAttribute(SESSION_LAST_GENERATED_AT, generatedAt);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", "SNAPSHOT_RECORDED");
        payload.put("generatedAt", generatedAt);
        payload.put("requestedBy", currentUser.getEmail());
        payload.put("totalEvents", report.totalEvents());
        payload.put("totalConfirmedRegistrations", report.totalConfirmedRegistrations());
        payload.put("overallOccupancyRate", report.overallOccupancyRate());

        resp.setStatus(HttpServletResponse.SC_OK);
        resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resp.setContentType("application/json");
        resp.getWriter().write(jsonMapper.writeValueAsString(payload));
    }

    @Override
    public void destroy() {
        log.info("EventReportServlet destroyed after {} total invocations", invocationCount.get());
        super.destroy();
    }

    public long getInvocationCount() {
        return invocationCount.get();
    }

    private Optional<User> resolveAuthorizedUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())) {
            return Optional.empty();
        }
        return userRepository.findByEmail(authentication.getName())
                .filter(user -> UserRole.fromString(user.getRole()).canManageEvents());
    }

    private void writeJsonReport(
            HttpServletRequest req,
            HttpServletResponse resp,
            EventAnalyticsReport report,
            HttpSession session) throws IOException {

        ServletContext context = req.getServletContext();
        Object activeSessions = context != null ? context.getAttribute(AppLifecycleListener.ATTR_ACTIVE_SESSIONS) : null;
        Object totalRequests = context != null ? context.getAttribute(AppLifecycleListener.ATTR_TOTAL_REQUESTS) : null;

        Map<String, Object> servletLifecycle = new LinkedHashMap<>();
        servletLifecycle.put("servletName", getServletName() != null ? getServletName() : "eventReportServlet");
        servletLifecycle.put("reportTitle", reportTitle);
        servletLifecycle.put("initializedAt", initializedAt != null ? initializedAt.toString() : null);
        servletLifecycle.put("invocationCount", invocationCount.get());
        servletLifecycle.put("activeSessions",
                activeSessions instanceof AtomicInteger ai ? ai.get() : 0);
        servletLifecycle.put("totalTrackedRequests",
                totalRequests instanceof AtomicLong al ? al.get() : 0L);
        servletLifecycle.put("lastSessionReportAt",
                session != null ? session.getAttribute(SESSION_LAST_GENERATED_AT) : null);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("servletLifecycle", servletLifecycle);
        body.put("report", report);

        resp.setStatus(HttpServletResponse.SC_OK);
        resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resp.setContentType("application/json");
        resp.getWriter().write(jsonMapper.writeValueAsString(body));
    }

    private void writeCsvReport(HttpServletResponse resp, EventAnalyticsReport report) throws IOException {
        resp.setStatus(HttpServletResponse.SC_OK);
        resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resp.setContentType("text/csv; charset=UTF-8");
        resp.setHeader("Content-Disposition", "attachment; filename=\"event-report.csv\"");

        PrintWriter writer = resp.getWriter();
        writer.println("Event ID,Title,Location,Event Date,Organizer,Capacity,Available Seats,Confirmed,Cancelled,Occupancy %");

        for (EventOccupancyMetric metric : report.eventMetrics()) {
            writer.printf("%d,%s,%s,%s,%s,%d,%d,%d,%d,%.2f%n",
                    metric.eventId(),
                    escapeCsv(metric.title()),
                    escapeCsv(metric.location()),
                    escapeCsv(metric.eventDate() != null ? metric.eventDate().toString() : ""),
                    escapeCsv(metric.organizerName()),
                    metric.capacity(),
                    metric.availableSeats(),
                    metric.confirmedRegistrations(),
                    metric.cancelledRegistrations(),
                    metric.occupancyPercentage());
        }
        writer.flush();
    }

    private void writeError(HttpServletResponse resp, int status, String message) throws IOException {
        resp.setStatus(status);
        resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resp.setContentType("application/json");
        resp.getWriter().write(jsonMapper.writeValueAsString(Map.of(
                "status", status,
                "message", message
        )));
    }

    private String escapeCsv(String value) {
        if (value == null) {
            return "\"\"";
        }

        // Spreadsheet applications may execute cells beginning with formula markers.
        // Also handle formula markers preceded by whitespace/control characters.
        int firstNonWhitespace = 0;
        while (firstNonWhitespace < value.length()
                && Character.isWhitespace(value.charAt(firstNonWhitespace))) {
            firstNonWhitespace++;
        }

        boolean dangerousFirstCharacter = !value.isEmpty()
                && (value.charAt(0) == '\t' || value.charAt(0) == '\r' || value.charAt(0) == '\n');
        boolean formulaAfterWhitespace = firstNonWhitespace < value.length()
                && "=+-@".indexOf(value.charAt(firstNonWhitespace)) >= 0;
        if (dangerousFirstCharacter || formulaAfterWhitespace) {
            value = "'" + value;
        }

        String sanitized = value.replace("\"", "\"\"");
        return "\"" + sanitized + "\"";
    }
}
