package com.eventmanagment.web;

import com.eventmanagment.dao.EventAnalyticsDao;
import com.eventmanagment.dto.EventAnalyticsReport;
import com.eventmanagment.dto.EventOccupancyMetric;
import com.eventmanagment.entity.User;
import com.eventmanagment.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EventReportServletUnitTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void servletLifecycleShouldInitializeServeJsonCsvAndDestroyCleanly() throws Exception {
        EventAnalyticsDao dao = mock(EventAnalyticsDao.class);
        UserRepository userRepo = mock(UserRepository.class);
        JsonMapper jsonMapper = JsonMapper.builder().build();

        User admin = new User("Admin", "admin@event.com", "+91 90000 00001", "ADMIN");
        admin.setId(1L);
        when(userRepo.findByEmail("admin@event.com")).thenReturn(Optional.of(admin));

        EventOccupancyMetric metric = new EventOccupancyMetric(
                1L, "Spring Summit", "Hyderabad", LocalDateTime.now().plusDays(10),
                50, 40, 10, 1, 20.0, "Organizer"
        );
        EventOccupancyMetric formulaLikeMetric = new EventOccupancyMetric(
                2L, "=HYPERLINK(\"https://example.invalid\",\"open\")", "Spreadsheet Test",
                LocalDateTime.now().plusDays(12), 10, 10, 0, 0, 0.0, "Organizer"
        );
        EventAnalyticsReport report = new EventAnalyticsReport(
                Instant.now(), 2, 60, 10, 1, 16.67, Map.of("ADMIN", 1L),
                List.of(metric, formulaLikeMetric)
        );
        when(dao.generateAnalyticsReport(null)).thenReturn(report);

        MockServletContext servletContext = new MockServletContext();
        servletContext.setAttribute(AppLifecycleListener.ATTR_ACTIVE_SESSIONS, new AtomicInteger(2));
        servletContext.setAttribute(AppLifecycleListener.ATTR_TOTAL_REQUESTS, new AtomicLong(15));

        MockServletConfig servletConfig = new MockServletConfig(servletContext, "eventReportServlet");
        servletConfig.addInitParameter("reportTitle", "Unit Test JDBC Report");
        servletConfig.addInitParameter("defaultFormat", "json");

        EventReportServlet servlet = new EventReportServlet(dao, userRepo, jsonMapper);
        servlet.init(servletConfig);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "admin@event.com",
                        "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
                )
        );

        MockHttpServletRequest jsonRequest = new MockHttpServletRequest("GET", "/servlets/event-report");
        jsonRequest.setParameter("format", "json");
        MockHttpServletResponse jsonResponse = new MockHttpServletResponse();

        servlet.service(jsonRequest, jsonResponse);

        assertThat(jsonResponse.getStatus()).isEqualTo(200);
        assertThat(jsonResponse.getHeader("X-Servlet-Name")).isEqualTo("eventReportServlet");
        assertThat(jsonResponse.getHeader("X-Servlet-Invocations")).isEqualTo("1");
        assertThat(jsonResponse.getContentAsString()).contains("Unit Test JDBC Report", "Spring Summit");

        MockHttpServletRequest csvRequest = new MockHttpServletRequest("GET", "/servlets/event-report");
        csvRequest.setParameter("format", "csv");
        MockHttpServletResponse csvResponse = new MockHttpServletResponse();

        servlet.service(csvRequest, csvResponse);

        assertThat(csvResponse.getStatus()).isEqualTo(200);
        assertThat(csvResponse.getContentType()).contains("text/csv");
        assertThat(csvResponse.getHeader("Content-Disposition")).contains("event-report.csv");
        assertThat(csvResponse.getContentAsString()).contains("Spring Summit", "Hyderabad");
        assertThat(csvResponse.getContentAsString()).contains("'=HYPERLINK");
        assertThat(servlet.getInvocationCount()).isEqualTo(2);

        servlet.destroy();
    }
}
