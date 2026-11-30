package com.eventmanagment.controller;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Public OpenAPI 3.0 document for the EventFlow API. */
@RestController
@RequestMapping("/api/docs")
public class ApiDocsController {

    @GetMapping(value = "/openapi.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> getOpenApiSpec() {
        Map<String, Object> paths = new LinkedHashMap<>();
        paths.put("/api/health", Map.of("get", get("Health", "Minimal public application/database status", false)));
        paths.put("/api/analytics/health/details", Map.of("get", get("Health", "Detailed database and Servlet diagnostics (ADMIN only)", true)));
        paths.put("/csrf", Map.of("get", get("Security", "Obtain the CSRF cookie/token for state-changing requests", false)));
        paths.put("/api/users/register", Map.of("post", post("Users", "Register a public attendee", "UserSignup", false, 201)));
        paths.put("/api/users/login", Map.of("post", post("Users", "Authenticate and create a session", "Login", false, 200)));
        paths.put("/api/users/me", Map.of("get", get("Users", "Get the current session user", true)));
        paths.put("/api/users", Map.of(
                "get", get("Users", "List users (ADMIN only)", true),
                "post", post("Users", "Create a user (ADMIN only)", "UserCreate", true, 201)));
        paths.put("/api/users/{id}", Map.of(
                "get", getWithId("Users", "Get a user by ID", true),
                "put", putWithId("Users", "Update user profile (ADMIN or owner; role changes are restricted)", "UserUpdate", true),
                "delete", deleteWithId("Users", "Delete user (ADMIN only)", true)));
        paths.put("/api/events", Map.of(
                "get", get("Events", "List all events", false),
                "post", post("Events", "Create event (ADMIN or ORGANIZER)", "EventInput", true, 201)));
        paths.put("/api/events/search", Map.of("get", get("Events", "Paginated JDBC event search/filter", false,
                List.of(param("q", "query", "string", false), param("location", "query", "string", false),
                        param("onlyAvailable", "query", "boolean", false, "false"),
                        param("page", "query", "integer", false, "0"),
                        param("size", "query", "integer", false, "10")))));
        paths.put("/api/events/{id}", Map.of(
                "get", getWithId("Events", "Get event details", false),
                "put", putWithId("Events", "Update event (ADMIN or owning ORGANIZER)", "EventInput", true),
                "delete", deleteWithId("Events", "Delete event (ADMIN or owning ORGANIZER)", true)));
        paths.put("/api/registrations", Map.of(
                "get", get("Registrations", "List registrations scoped by role", true),
                "post", post("Registrations", "Register current ATTENDEE for an event", "RegistrationInput", true, 201)));
        paths.put("/api/registrations/event/{eventId}", Map.of("get", getWithId("Registrations", "Registrations for an event (role-scoped)", true, "eventId")));
        paths.put("/api/registrations/user/{userId}", Map.of("get", getWithId("Registrations", "Registrations for a user (role-scoped)", true, "userId")));
        paths.put("/api/registrations/{id}", Map.of("delete", deleteWithId("Registrations", "Cancel registration", true)));
        paths.put("/api/analytics/summary", Map.of("get", get("Analytics", "JDBC occupancy summary (ADMIN/ORGANIZER)", true)));
        paths.put("/api/analytics/audit-logs", Map.of("get", get("Analytics", "Recent audit entries (ADMIN)", true,
                List.of(param("limit", "query", "integer", false, "25")))));
        paths.put("/api/analytics/events/{eventId}/organizer", Map.of("put", putWithId("Analytics", "Reassign event organizer (ADMIN)", "OrganizerReassignment", true, "eventId")));
        paths.put("/servlets/event-report", Map.of(
                "get", get("Servlets", "JDBC report JSON or CSV (ADMIN/ORGANIZER)", true,
                        List.of(param("format", "query", "string", false, "json", List.of("json", "csv")))),
                "post", operation("Servlets", "Store a report snapshot in session (ADMIN/ORGANIZER)", true, null, null, "post", 200)));
        paths.put("/logout", Map.of("post", operation("Authentication", "Invalidate current session", true, null, null, "post", 204)));

        Map<String, Object> schemas = new LinkedHashMap<>();
        schemas.put("Login", objectSchema(Map.of(
                "identifier", stringField("Email or username", false),
                "email", stringField("Alternative email field", false),
                "password", stringField("Password", true),
                "role", enumField("Optional selected role", List.of("ADMIN", "ORGANIZER", "ATTENDEE"), false)),
                List.of("password")));
        schemas.put("UserSignup", objectSchema(Map.of(
                "name", stringField("Full name", true), "email", emailField(true),
                "phone", stringField("Phone number", true), "password", passwordField(true)),
                List.of("name", "email", "phone", "password")));
        schemas.put("UserCreate", objectSchema(Map.of(
                "name", stringField("Full name", true), "email", emailField(true),
                "phone", stringField("Phone number", true), "password", passwordField(true),
                "role", enumField("Account role", List.of("ADMIN", "ORGANIZER", "ATTENDEE"), true)),
                List.of("name", "email", "phone", "password", "role")));
        schemas.put("UserUpdate", objectSchema(Map.of(
                "name", stringField("Full name", false), "email", emailField(false),
                "phone", stringField("Phone number", false), "password", passwordField(false),
                "role", enumField("Role; role changes require ADMIN", List.of("ADMIN", "ORGANIZER", "ATTENDEE"), false)), List.of("name", "email", "phone")));
        schemas.put("User", objectSchema(Map.of(
                "id", integerField("User ID"), "name", stringField("Full name", true),
                "email", emailField(true), "phone", stringField("Phone", true),
                "role", enumField("Role", List.of("ADMIN", "ORGANIZER", "ATTENDEE"), true),
                "createdAt", dateTimeField()), List.of("id", "name", "email", "phone", "role")));
        schemas.put("EventInput", objectSchema(Map.of(
                "title", stringField("Event title (max 200)", true),
                "description", stringField("Event description (max 2000)", true),
                "location", stringField("Event location (max 255)", true),
                "eventDate", dateTimeField(), "capacity", integerField("Capacity; minimum 1")),
                List.of("title", "description", "location", "eventDate", "capacity")));
        schemas.put("Event", objectSchema(Map.of(
                "id", integerField("Event ID"), "title", stringField("Title", true),
                "description", stringField("Description", true), "location", stringField("Location", true),
                "eventDate", dateTimeField(), "capacity", integerField("Capacity"),
                "availableSeats", integerField("Available seats"), "organizerId", integerField("Organizer ID")),
                List.of("id", "title", "description", "location", "eventDate", "capacity", "availableSeats")));
        schemas.put("RegistrationInput", objectSchema(Map.of("eventId", integerField("Event to register for")), List.of("eventId")));
        schemas.put("Registration", objectSchema(Map.of(
                "id", integerField("Registration ID"), "eventId", integerField("Event ID"),
                "userId", integerField("Attendee ID"), "attendeeName", stringField("Attendee name", true),
                "attendeeEmail", emailField(true), "status", enumField("Status", List.of("CONFIRMED", "CANCELLED"), true),
                "registeredAt", dateTimeField()), List.of("id", "eventId", "userId", "status")));
        schemas.put("OrganizerReassignment", objectSchema(Map.of("organizerId", integerField("New organizer ID")), List.of("organizerId")));
        schemas.put("PageResponseEvent", objectSchema(Map.of(
                "items", arraySchema(Map.of("$ref", "#/components/schemas/Event")),
                "page", integerField("Zero-based page"), "size", integerField("Page size"),
                "totalElements", integerField("Total result count"), "totalPages", integerField("Page count"),
                "hasNext", boolField(), "hasPrevious", boolField()), List.of("items", "page", "size", "totalElements", "totalPages", "hasNext", "hasPrevious")));

        Map<String, Object> spec = new LinkedHashMap<>();
        spec.put("openapi", "3.0.3");
        spec.put("info", Map.of("title", "EventFlow Event Management API", "version", "1.0.0",
                "description", "Session-authenticated API. Protected state-changing requests require the X-XSRF-TOKEN header. Public event reads and attendee signup are available without a session."));
        spec.put("servers", List.of(Map.of("url", "/", "description", "Current application host")));
        spec.put("tags", List.of(Map.of("name", "Users"), Map.of("name", "Events"), Map.of("name", "Registrations"), Map.of("name", "Analytics"), Map.of("name", "Health"), Map.of("name", "Security"), Map.of("name", "Servlets"), Map.of("name", "Authentication")));
        spec.put("paths", paths);
        spec.put("components", Map.of("securitySchemes", Map.of("sessionCookie", Map.of("type", "apiKey", "in", "cookie", "name", "JSESSIONID"),
                "csrfHeader", Map.of("type", "apiKey", "in", "header", "name", "X-XSRF-TOKEN")), "schemas", schemas));
        return ResponseEntity.ok(spec);
    }

    private Map<String, Object> get(String tag, String summary, boolean secured) { return operation(tag, summary, secured, null, null, "get", 200); }
    private Map<String, Object> get(String tag, String summary, boolean secured, List<Map<String, Object>> parameters) { return operation(tag, summary, secured, parameters, null, "get", 200); }
    private Map<String, Object> getWithId(String tag, String summary, boolean secured) { return getWithId(tag, summary, secured, "id"); }
    private Map<String, Object> getWithId(String tag, String summary, boolean secured, String idName) { return operation(tag, summary, secured, List.of(param(idName, "path", "integer", true)), null, "get", 200); }
    private Map<String, Object> post(String tag, String summary, String schema, boolean secured, int status) { return operation(tag, summary, secured, null, schema, "post", status); }
    private Map<String, Object> putWithId(String tag, String summary, String schema, boolean secured) { return putWithId(tag, summary, schema, secured, "id"); }
    private Map<String, Object> putWithId(String tag, String summary, String schema, boolean secured, String idName) { return operation(tag, summary, secured, List.of(param(idName, "path", "integer", true)), schema, "put", 200); }
    private Map<String, Object> deleteWithId(String tag, String summary, boolean secured) { return operation(tag, summary, secured, List.of(param("id", "path", "integer", true)), null, "delete", 204); }

    private Map<String, Object> operation(String tag, String summary, boolean secured, List<Map<String, Object>> parameters, String requestSchema, String httpMethod, Integer status) {
        Map<String, Object> op = new LinkedHashMap<>();
        op.put("tags", List.of(tag)); op.put("summary", summary); op.put("operationId", slug(summary));
        if (parameters != null && !parameters.isEmpty()) op.put("parameters", parameters);
        boolean mutating = List.of("post", "put", "patch", "delete").contains(httpMethod.toLowerCase());
        if (secured && mutating) op.put("security", List.of(Map.of("sessionCookie", List.of(), "csrfHeader", List.of())));
        else if (secured) op.put("security", List.of(Map.of("sessionCookie", List.of())));
        else if (mutating) op.put("security", List.of(Map.of("csrfHeader", List.of())));
        if (requestSchema != null) op.put("requestBody", Map.of("required", true, "content", Map.of("application/json", Map.of("schema", Map.of("$ref", "#/components/schemas/" + requestSchema)))));
        Map<String, Object> responses = new LinkedHashMap<>();
        responses.put(String.valueOf(status), Map.of("description", status == 204 ? "No content" : "Successful response"));
        responses.put("400", response("Invalid request or validation error"));
        if (secured) responses.put("401", response("Authentication required"));
        responses.put("403", response("Insufficient role or CSRF validation failed"));
        responses.put("404", response("Resource not found"));
        if (requestSchema != null) responses.put("409", response("Conflict (duplicate or business-rule conflict)"));
        if ("Health".equals(tag)) responses.put("503", response("Database or dependent service is degraded"));
        if (summary.contains("Authenticate")) responses.put("429", response("Login rate limit exceeded"));
        op.put("responses", responses);
        return op;
    }
    private Map<String, Object> response(String description) { return Map.of("description", description); }
    private Map<String, Object> param(String name, String in, String type, boolean required) { return param(name, in, type, required, null, null); }
    private Map<String, Object> param(String name, String in, String type, boolean required, String defaultValue) { return param(name, in, type, required, defaultValue, null); }
    private Map<String, Object> param(String name, String in, String type, boolean required, String defaultValue, List<String> allowed) {
        Map<String, Object> parameter = new LinkedHashMap<>(); parameter.put("name", name); parameter.put("in", in); parameter.put("required", required);
        Map<String, Object> schema = new LinkedHashMap<>(); schema.put("type", type); if (defaultValue != null) { Object typedDefault = "integer".equals(type) ? Integer.parseInt(defaultValue) : "boolean".equals(type) ? Boolean.parseBoolean(defaultValue) : defaultValue; schema.put("default", typedDefault); } if (allowed != null) schema.put("enum", allowed);
        parameter.put("schema", schema); return parameter;
    }
    private Map<String, Object> objectSchema(Map<String, Object> properties, List<String> required) { return Map.of("type", "object", "properties", properties, "required", required); }
    private Map<String, Object> stringField(String description, boolean required) { return Map.of("type", "string", "description", description); }
    private Map<String, Object> emailField(boolean required) { return Map.of("type", "string", "format", "email"); }
    private Map<String, Object> passwordField(boolean required) { return Map.of("type", "string", "format", "password", "minLength", 6, "maxLength", 100); }
    private Map<String, Object> enumField(String description, List<String> values, boolean required) { return Map.of("type", "string", "description", description, "enum", values); }
    private Map<String, Object> integerField(String description) { return Map.of("type", "integer", "format", "int64", "description", description); }
    private Map<String, Object> dateTimeField() { return Map.of("type", "string", "format", "date-time", "description", "ISO local date-time (example: 2027-01-15T18:30:00) in current app usage"); }
    private Map<String, Object> boolField() { return Map.of("type", "boolean"); }
    private Map<String, Object> arraySchema(Map<String, Object> items) { return Map.of("type", "array", "items", items); }
    private String slug(String summary) { return summary.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", ""); }
}
