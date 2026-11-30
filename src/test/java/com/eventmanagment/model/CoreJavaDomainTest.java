package com.eventmanagment.model;

import com.eventmanagment.dto.LoginRequest;
import com.eventmanagment.dto.PageResponse;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CoreJavaDomainTest {

    @Test
    void userRoleShouldParseCaseInsensitivelyAndExposeCapabilities() {
        assertThat(UserRole.fromString(" admin ")).isEqualTo(UserRole.ADMIN);
        assertThat(UserRole.ADMIN.canManageEvents()).isTrue();
        assertThat(UserRole.ADMIN.canManageUsers()).isTrue();
        assertThat(UserRole.ADMIN.authority()).isEqualTo("ROLE_ADMIN");

        assertThat(UserRole.ORGANIZER.canManageEvents()).isTrue();
        assertThat(UserRole.ORGANIZER.canManageUsers()).isFalse();

        assertThat(UserRole.ATTENDEE.canManageEvents()).isFalse();
        assertThat(UserRole.ATTENDEE.canManageUsers()).isFalse();

        assertThatThrownBy(() -> UserRole.fromString("GUEST"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> UserRole.fromString(" "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void registrationStatusShouldParseAndReportStates() {
        assertThat(RegistrationStatus.fromString("confirmed").isConfirmed()).isTrue();
        assertThat(RegistrationStatus.fromString("CANCELLED").isCancelled()).isTrue();

        assertThatThrownBy(() -> RegistrationStatus.fromString("PENDING"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void pageResponseShouldCalculatePaginationMetadataAndRemainImmutable() {
        PageResponse<String> page = PageResponse.of(List.of("a", "b"), 0, 2, 5);

        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.hasPrevious()).isFalse();
        assertThat(page.hasNext()).isTrue();
        assertThatThrownBy(() -> page.items().add("c"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void loginRequestShouldResolveIdentifierOrFallbackToEmail() {
        LoginRequest withIdentifier = new LoginRequest("  admin@event.com ", "other@event.com", "secret", "ADMIN");
        assertThat(withIdentifier.resolvedIdentifier()).isEqualTo("admin@event.com");

        LoginRequest withEmailFallback = new LoginRequest(null, "  user@event.com ", "secret", "ATTENDEE");
        assertThat(withEmailFallback.resolvedIdentifier()).isEqualTo("user@event.com");
    }
}
