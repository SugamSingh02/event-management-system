package com.eventmanagment.config;

import com.eventmanagment.entity.User;
import com.eventmanagment.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class AdminBootstrapTest {

    @Test
    void createsFirstAdminOnlyWhenNoAdminExists() {
        UserRepository repository = mock(UserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(repository.existsByRole("ADMIN")).thenReturn(false);
        when(repository.findByEmail("admin@example.com")).thenReturn(java.util.Optional.empty());
        when(encoder.encode("strong-password-123")).thenReturn("encoded-password");

        AdminBootstrap bootstrap = new AdminBootstrap(repository, encoder,
                "Initial Admin", "ADMIN@example.com", "+1 555 0100", "strong-password-123");
        bootstrap.run();

        verify(repository).save(argThat(user -> "ADMIN".equals(user.getRole())
                && "admin@example.com".equals(user.getEmail())
                && "encoded-password".equals(user.getPassword())));
    }


    @Test
    void doesNotCreateAnotherAdminWhenOneAlreadyExists() {
        UserRepository repository = mock(UserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(repository.existsByRole("ADMIN")).thenReturn(true);

        new AdminBootstrap(repository, encoder, "", "", "", "").run();

        verify(repository, never()).save(any(User.class));
        verifyNoInteractions(encoder);
    }


    @Test
    void refusesWeakOrIncompleteBootstrapConfiguration() {
        UserRepository repository = mock(UserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(repository.existsByRole("ADMIN")).thenReturn(false);

        AdminBootstrap bootstrap = new AdminBootstrap(repository, encoder,
                "", "", "", "short");
        assertThrows(IllegalStateException.class, bootstrap::run);
        verify(repository, never()).save(any(User.class));
    }
}
