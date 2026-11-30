package com.eventmanagment.controller;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ApiDocsControllerTest {

    @Test
    void openApiDocumentIncludesMajorRoutesAndSchemas() {
        Map<String, Object> spec = new ApiDocsController().getOpenApiSpec().getBody();
        assertNotNull(spec);
        assertEquals("3.0.3", spec.get("openapi"));

        @SuppressWarnings("unchecked")
        Map<String, Object> paths = (Map<String, Object>) spec.get("paths");
        assertTrue(paths.containsKey("/api/users/login"));
        assertTrue(paths.containsKey("/api/events/search"));
        assertTrue(paths.containsKey("/api/registrations"));
        assertTrue(paths.containsKey("/api/analytics/summary"));
        assertTrue(paths.containsKey("/api/health"));
        assertTrue(paths.containsKey("/api/analytics/health/details"));
        assertTrue(paths.containsKey("/servlets/event-report"));
        assertTrue(paths.containsKey("/logout"));

        @SuppressWarnings("unchecked")
        Map<String, Object> components = (Map<String, Object>) spec.get("components");
        @SuppressWarnings("unchecked")
        Map<String, Object> schemas = (Map<String, Object>) components.get("schemas");
        assertTrue(schemas.containsKey("UserSignup"));
        assertTrue(schemas.containsKey("EventInput"));
        assertTrue(schemas.containsKey("RegistrationInput"));
    }
}
