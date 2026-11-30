package com.eventmanagment.config;

import com.eventmanagment.entity.User;
import com.eventmanagment.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;

/** Optional one-time admin account bootstrap for deployments with no admin yet. */
@Component
@ConditionalOnProperty(name = "app.bootstrap.admin.enabled", havingValue = "true")
public class AdminBootstrap implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String name;
    private final String email;
    private final String phone;
    private final String password;

    public AdminBootstrap(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${app.bootstrap.admin.name:}") String name,
            @Value("${app.bootstrap.admin.email:}") String email,
            @Value("${app.bootstrap.admin.phone:}") String phone,
            @Value("${app.bootstrap.admin.password:}") String password) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.name = name == null ? "" : name.trim();
        this.email = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        this.phone = phone == null ? "" : phone.trim();
        this.password = password == null ? "" : password;
    }

    @Override
    public void run(String... args) {
        if (userRepository.existsByRole("ADMIN")) {
            log.info("Admin bootstrap skipped: an ADMIN account already exists.");
            return;
        }

        if (name.isBlank() || email.isBlank() || phone.isBlank() || password.length() < 12) {
            throw new IllegalStateException("Admin bootstrap is enabled but name/email/phone are missing or password is shorter than 12 characters.");
        }

        if (userRepository.findByEmail(email).isPresent()) {
            throw new IllegalStateException("Admin bootstrap email already belongs to a non-admin account; choose another email.");
        }

        User admin = new User(name, email, phone, passwordEncoder.encode(password), "ADMIN");
        userRepository.save(admin);
        log.warn("Bootstrap administrator created for {}. Disable APP_BOOTSTRAP_ADMIN_ENABLED after initial provisioning.", email);
    }
}
