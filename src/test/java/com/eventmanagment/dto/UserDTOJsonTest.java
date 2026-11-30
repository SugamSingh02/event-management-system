package com.eventmanagment.dto;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class UserDTOJsonTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void passwordIsAcceptedOnInputButNeverSerialized() throws Exception {
        UserDTO input = jsonMapper.readValue("""
                {
                  "name": "Test User",
                  "email": "test@example.com",
                  "phone": "+91 90000 00000",
                  "password": "secret123",
                  "role": "ATTENDEE"
                }
                """, UserDTO.class);

        assertThat(input.getPassword()).isEqualTo("secret123");

        String json = jsonMapper.writeValueAsString(input);
        assertThat(json).doesNotContain("password", "secret123");
    }
}
