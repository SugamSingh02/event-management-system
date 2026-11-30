package com.eventmanagment;

import com.eventmanagment.dao.EventAnalyticsDao;
import com.eventmanagment.dto.EventDTO;
import com.eventmanagment.dto.JdbcHealthStatus;
import com.eventmanagment.dto.UserDTO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class JdbcAndServletIntegrationTests {

    @LocalServerPort
    private int port;

    @Autowired
    private EventAnalyticsDao eventAnalyticsDao;

    @Autowired
    private JsonMapper jsonMapper;

    @Test
    void jdbcHealthAndServletFilterHeadersShouldWork() throws Exception {
        JdbcHealthStatus diagnostics = eventAnalyticsDao.getDatabaseDiagnostics();
        assertThat(diagnostics.databaseReachable()).isTrue();
        assertThat(diagnostics.databaseProductName()).containsIgnoringCase("MySQL");
        assertThat(diagnostics.detectedTables()).contains("events", "users", "registrations");

        HttpURLConnection conn = TestHttpHelper.openConnection(String.valueOf(port), "/api/health", "GET");
        int status = conn.getResponseCode();
        String body = TestHttpHelper.readResponseBody(conn);

        assertThat(status).isEqualTo(200);
        assertThat(conn.getHeaderField("X-Request-Id")).isNotBlank();
        assertThat(conn.getHeaderField("X-Servlet-Filter")).isEqualTo("requestLifecycleFilter");

        JsonNode root = jsonMapper.readTree(body);
        assertThat(root.path("status").asString()).isEqualTo("UP");
        assertThat(root.has("database")).isFalse();
        assertThat(root.has("servletRuntime")).isFalse();
        conn.disconnect();

        HttpURLConnection guestDetails = TestHttpHelper.openConnection(
                String.valueOf(port), "/api/analytics/health/details", "GET");
        assertThat(guestDetails.getResponseCode()).isEqualTo(403);
        guestDetails.disconnect();

        String adminCookie = login("admin@event.com", "admin123", "ADMIN");
        HttpURLConnection adminDetails = TestHttpHelper.openConnection(
                String.valueOf(port), "/api/analytics/health/details", "GET");
        TestHttpHelper.setCookie(adminDetails, adminCookie);
        assertThat(adminDetails.getResponseCode()).isEqualTo(200);
        JsonNode details = jsonMapper.readTree(TestHttpHelper.readResponseBody(adminDetails));
        assertThat(details.path("database").path("databaseReachable").asBoolean()).isTrue();
        assertThat(details.path("database").path("detectedTables").toString())
                .contains("events", "users", "registrations");
        adminDetails.disconnect();
    }

    @Test
    void jdbcSearchShouldPaginateFilterAndResistSqlInjection() throws Exception {
        String encodedInjection = URLEncoder.encode("' OR '1'='1", StandardCharsets.UTF_8);
        HttpURLConnection injectionConn = TestHttpHelper.openConnection(
                String.valueOf(port),
                "/api/events/search?q=" + encodedInjection + "&page=0&size=5",
                "GET"
        );
        int injStatus = injectionConn.getResponseCode();
        String injBody = TestHttpHelper.readResponseBody(injectionConn);
        injectionConn.disconnect();

        assertThat(injStatus).isEqualTo(200);
        JsonNode injNode = jsonMapper.readTree(injBody);
        assertThat(injNode.path("totalElements").asLong()).isZero();

        HttpURLConnection searchConn = TestHttpHelper.openConnection(
                String.valueOf(port),
                "/api/events/search?onlyAvailable=true&page=0&size=1",
                "GET"
        );
        int status = searchConn.getResponseCode();
        String body = TestHttpHelper.readResponseBody(searchConn);
        searchConn.disconnect();

        assertThat(status).isEqualTo(200);
        JsonNode node = jsonMapper.readTree(body);
        assertThat(node.path("size").asInt()).isEqualTo(1);
        assertThat(node.path("items").size()).isLessThanOrEqualTo(1);
        assertThat(node.path("totalElements").asLong()).isGreaterThanOrEqualTo(1L);
    }

    @Test
    void servletReportAndJdbcAnalyticsShouldEnforceRbacAndReturnJsonAndCsv() throws Exception {
        // Unauthenticated access to servlet must be blocked
        HttpURLConnection guestConn = TestHttpHelper.openConnection(
                String.valueOf(port), "/servlets/event-report", "GET");
        int guestStatus = guestConn.getResponseCode();
        guestConn.disconnect();
        assertThat(guestStatus).isEqualTo(403);

        // Attendee access to servlet must be blocked
        String attendeeCookie = login("attendee@event.com", "attendee123", "ATTENDEE");
        HttpURLConnection attendeeConn = TestHttpHelper.openConnection(
                String.valueOf(port), "/servlets/event-report", "GET");
        TestHttpHelper.setCookie(attendeeConn, attendeeCookie);
        int attendeeStatus = attendeeConn.getResponseCode();
        attendeeConn.disconnect();
        assertThat(attendeeStatus).isEqualTo(403);

        // Admin JSON report via Servlet
        String adminCookie = login("admin@event.com", "admin123", "ADMIN");
        HttpURLConnection jsonConn = TestHttpHelper.openConnection(
                String.valueOf(port), "/servlets/event-report?format=json", "GET");
        TestHttpHelper.setCookie(jsonConn, adminCookie);
        int jsonStatus = jsonConn.getResponseCode();
        String jsonBody = TestHttpHelper.readResponseBody(jsonConn);
        String servletNameHeader = jsonConn.getHeaderField("X-Servlet-Name");
        String invocationsHeader = jsonConn.getHeaderField("X-Servlet-Invocations");
        jsonConn.disconnect();

        assertThat(jsonStatus).isEqualTo(200);
        assertThat(servletNameHeader).isEqualTo("eventReportServlet");
        assertThat(Long.parseLong(invocationsHeader)).isGreaterThanOrEqualTo(1L);

        JsonNode reportJson = jsonMapper.readTree(jsonBody);
        assertThat(reportJson.path("servletLifecycle").path("reportTitle").asString())
                .isEqualTo("EventFlow Live JDBC Report");
        assertThat(reportJson.path("report").path("totalEvents").asInt()).isGreaterThanOrEqualTo(1);

        // Admin CSV export via Servlet
        HttpURLConnection csvConn = TestHttpHelper.openConnection(
                String.valueOf(port), "/servlets/event-report?format=csv", "GET");
        TestHttpHelper.setCookie(csvConn, adminCookie);
        int csvStatus = csvConn.getResponseCode();
        String csvBody = TestHttpHelper.readResponseBody(csvConn);
        String contentDisposition = csvConn.getHeaderField("Content-Disposition");
        csvConn.disconnect();

        assertThat(csvStatus).isEqualTo(200);
        assertThat(contentDisposition).contains("event-report.csv");
        assertThat(csvBody).contains("Event ID,Title,Location,Event Date");

        // Servlet POST snapshot recording
        HttpURLConnection postConn = TestHttpHelper.openConnection(
                String.valueOf(port), "/servlets/event-report", "POST");
        TestHttpHelper.setJsonRequest(postConn, adminCookie);
        TestHttpHelper.writeBody(postConn, "{}");
        int postStatus = postConn.getResponseCode();
        String postBody = TestHttpHelper.readResponseBody(postConn);
        postConn.disconnect();

        assertThat(postStatus).isEqualTo(200);
        assertThat(jsonMapper.readTree(postBody).path("status").asString()).isEqualTo("SNAPSHOT_RECORDED");

        // REST JDBC analytics endpoint
        HttpURLConnection analyticsConn = TestHttpHelper.openConnection(
                String.valueOf(port), "/api/analytics/summary", "GET");
        TestHttpHelper.setCookie(analyticsConn, adminCookie);
        int analyticsStatus = analyticsConn.getResponseCode();
        String analyticsBody = TestHttpHelper.readResponseBody(analyticsConn);
        analyticsConn.disconnect();

        assertThat(analyticsStatus).isEqualTo(200);
        assertThat(jsonMapper.readTree(analyticsBody).path("usersByRole").isObject()).isTrue();
    }

    @Test
    void jdbcOrganizerReassignmentShouldCommitForOrganizerAndRollbackForAttendee() throws Exception {
        String adminCookie = login("admin@event.com", "admin123", "ADMIN");
        String organizerCookie = login("organizer@event.com", "organizer123", "ORGANIZER");

        // Create an event as organizer
        EventDTO createdEvent = createEvent(organizerCookie, "JDBC Reassign Event", 10);

        // Create a second organizer via admin
        String orgEmail = "jdbc.org." + System.nanoTime() + "@example.com";
        UserDTO secondOrg = createUserAsAdmin(adminCookie, orgEmail, "ORGANIZER");
        String attendeeEmail = "jdbc.att." + System.nanoTime() + "@example.com";
        UserDTO attendee = registerAttendee(attendeeEmail);

        // Attempt to reassign to ATTENDEE -> must rollback & return 400
        HttpURLConnection badReassign = TestHttpHelper.openConnection(
                String.valueOf(port),
                "/api/analytics/events/" + createdEvent.getId() + "/organizer",
                "PUT"
        );
        TestHttpHelper.setJsonRequest(badReassign, adminCookie);
        TestHttpHelper.writeBody(badReassign, "{\"organizerId\": " + attendee.getId() + "}");
        int badStatus = badReassign.getResponseCode();
        String badBody = TestHttpHelper.readResponseBody(badReassign);
        badReassign.disconnect();

        assertThat(badStatus).isEqualTo(400);
        assertThat(badBody).contains("INVALID_ORGANIZER_ROLE");

        // Reassign to valid ORGANIZER -> must commit & return 200
        HttpURLConnection goodReassign = TestHttpHelper.openConnection(
                String.valueOf(port),
                "/api/analytics/events/" + createdEvent.getId() + "/organizer",
                "PUT"
        );
        TestHttpHelper.setJsonRequest(goodReassign, adminCookie);
        TestHttpHelper.writeBody(goodReassign, "{\"organizerId\": " + secondOrg.getId() + "}");
        int goodStatus = goodReassign.getResponseCode();
        goodReassign.disconnect();

        assertThat(goodStatus).isEqualTo(200);

        // Verify persisted organizerId changed
        HttpURLConnection getEvent = TestHttpHelper.openConnection(
                String.valueOf(port), "/api/events/" + createdEvent.getId(), "GET");
        String eventJson = TestHttpHelper.readResponseBody(getEvent);
        getEvent.disconnect();
        assertThat(jsonMapper.readTree(eventJson).path("organizerId").asLong()).isEqualTo(secondOrg.getId());
    }

    @Test
    void concurrentRegistrationsShouldNeverOversellEventCapacity() throws Exception {
        String organizerCookie = login("organizer@event.com", "organizer123", "ORGANIZER");
        EventDTO event = createEvent(organizerCookie, "Concurrency Stress Event", 2);

        int threads = 5;
        List<String> cookies = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            String email = "concurrent." + i + "." + System.nanoTime() + "@example.com";
            registerAttendee(email);
            cookies.add(login(email, "test123", "ATTENDEE"));
        }

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Integer>> tasks = new ArrayList<>();

        for (String cookie : cookies) {
            tasks.add(() -> {
                ready.countDown();
                start.await();
                HttpURLConnection conn = TestHttpHelper.openConnection(
                        String.valueOf(port), "/api/registrations", "POST");
                TestHttpHelper.setJsonRequest(conn, cookie);
                TestHttpHelper.writeBody(conn, "{\"eventId\": " + event.getId() + "}");
                int code = conn.getResponseCode();
                TestHttpHelper.readResponseBody(conn);
                conn.disconnect();
                return code;
            });
        }

        List<Future<Integer>> futures = new ArrayList<>();
        for (Callable<Integer> task : tasks) {
            futures.add(pool.submit(task));
        }

        ready.await();
        start.countDown();

        int successes = 0;
        int rejections = 0;
        for (Future<Integer> future : futures) {
            int code = future.get();
            if (code == 201) {
                successes++;
            } else if (code == 400) {
                rejections++;
            }
        }
        pool.shutdown();

        assertThat(successes).isEqualTo(2);
        assertThat(rejections).isEqualTo(3);

        HttpURLConnection getEvent = TestHttpHelper.openConnection(
                String.valueOf(port), "/api/events/" + event.getId(), "GET");
        String eventJson = TestHttpHelper.readResponseBody(getEvent);
        getEvent.disconnect();
        assertThat(jsonMapper.readTree(eventJson).path("availableSeats").asInt()).isZero();
    }

    private EventDTO createEvent(String cookie, String title, int capacity) throws Exception {
        HttpURLConnection conn = TestHttpHelper.openConnection(String.valueOf(port), "/api/events", "POST");
        TestHttpHelper.setJsonRequest(conn, cookie);
        String payload = """
                {
                    "title": "%s",
                    "description": "Integration test event",
                    "location": "Bengaluru",
                    "eventDate": "2028-06-15T18:00",
                    "capacity": %d
                }
                """.formatted(title, capacity);
        TestHttpHelper.writeBody(conn, payload);
        int status = conn.getResponseCode();
        String body = TestHttpHelper.readResponseBody(conn);
        conn.disconnect();
        assertThat(status).isEqualTo(201);
        return jsonMapper.readValue(body, EventDTO.class);
    }

    private UserDTO registerAttendee(String email) throws Exception {
        HttpURLConnection conn = TestHttpHelper.openConnection(String.valueOf(port), "/api/users/register", "POST");
        TestHttpHelper.setJsonRequest(conn, null);
        String payload = """
                {
                    "name": "Test Attendee",
                    "email": "%s",
                    "phone": "+91 90000 00999",
                    "password": "test123"
                }
                """.formatted(email);
        TestHttpHelper.writeBody(conn, payload);
        int status = conn.getResponseCode();
        String body = TestHttpHelper.readResponseBody(conn);
        conn.disconnect();
        assertThat(status).isEqualTo(201);
        return jsonMapper.readValue(body, UserDTO.class);
    }

    private UserDTO createUserAsAdmin(String adminCookie, String email, String role) throws Exception {
        HttpURLConnection conn = TestHttpHelper.openConnection(String.valueOf(port), "/api/users", "POST");
        TestHttpHelper.setJsonRequest(conn, adminCookie);
        String payload = """
                {
                    "name": "Managed User",
                    "email": "%s",
                    "phone": "+91 90000 00888",
                    "password": "user123",
                    "role": "%s"
                }
                """.formatted(email, role);
        TestHttpHelper.writeBody(conn, payload);
        int status = conn.getResponseCode();
        String body = TestHttpHelper.readResponseBody(conn);
        conn.disconnect();
        assertThat(status).isEqualTo(201);
        return jsonMapper.readValue(body, UserDTO.class);
    }

    private String login(String identifier, String password, String role) throws Exception {
        HttpURLConnection conn = TestHttpHelper.openConnection(String.valueOf(port), "/api/users/login", "POST");
        TestHttpHelper.setJsonRequest(conn, null);
        String payload = """
                {
                    "identifier": "%s",
                    "password": "%s",
                    "role": "%s"
                }
                """.formatted(identifier, password, role);
        TestHttpHelper.writeBody(conn, payload);
        int status = conn.getResponseCode();
        TestHttpHelper.readResponseBody(conn);
        assertThat(status).isEqualTo(200);
        String cookie = TestHttpHelper.extractSessionCookie(conn);
        conn.disconnect();
        return cookie;
    }
}
