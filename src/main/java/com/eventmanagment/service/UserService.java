package com.eventmanagment.service;

import com.eventmanagment.dao.AuditLogDao;
import com.eventmanagment.dto.UserDTO;
import com.eventmanagment.entity.User;
import com.eventmanagment.exception.BusinessRuleException;
import com.eventmanagment.exception.ResourceNotFoundException;
import com.eventmanagment.model.UserRole;
import com.eventmanagment.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticatedUserProvider authenticatedUserProvider;
    private final AuditLogDao auditLogDao;

    @Autowired
    public UserService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthenticatedUserProvider authenticatedUserProvider,
            AuditLogDao auditLogDao) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticatedUserProvider = authenticatedUserProvider;
        this.auditLogDao = auditLogDao;
    }

    public UserService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {
        this(userRepository, passwordEncoder, new AuthenticatedUserProvider(userRepository), null);
    }

    @Transactional
    public UserDTO registerUser(UserDTO dto) {
        String normalizedEmail = normalizeEmail(dto.getEmail());
        String normalizedName = normalizeText(dto.getName());
        String normalizedPassword = dto.getPassword() == null ? "" : dto.getPassword();

        if (normalizedEmail.isBlank() || normalizedName.isBlank() || normalizedPassword.isBlank()) {
            throw new IllegalArgumentException("Name, email and password are required");
        }

        if (userRepository.findByEmail(normalizedEmail).isPresent()) {
            throw new BusinessRuleException("DUPLICATE_EMAIL", "User with this email already exists");
        }

        User user = new User();
        user.setName(normalizedName);
        user.setEmail(normalizedEmail);
        user.setPhone(dto.getPhone());
        // Public self-registration is strictly restricted to ATTENDEE.
        user.setRole(UserRole.ATTENDEE.name());
        user.setPassword(passwordEncoder.encode(normalizedPassword));

        User saved = userRepository.save(user);
        recordAudit(saved.getEmail(), "USER_REGISTERED", saved.getId(), "Self-registered as ATTENDEE");
        return UserDTO.fromEntity(saved);
    }

    @Transactional
    public UserDTO createUser(UserDTO dto) {
        User currentUser = authenticatedUserProvider.getAuthenticatedUser();

        if (UserRole.fromString(currentUser.getRole()) != UserRole.ADMIN) {
            throw new AccessDeniedException("Only administrators can create users");
        }

        String normalizedEmail = normalizeEmail(dto.getEmail());
        String normalizedName = normalizeText(dto.getName());
        String normalizedPassword = dto.getPassword() == null ? "" : dto.getPassword();

        if (normalizedEmail.isBlank() || normalizedName.isBlank() || normalizedPassword.isBlank()) {
            throw new IllegalArgumentException("Name, email, password and role are required");
        }

        UserRole validatedRole = UserRole.fromString(dto.getRole());

        if (userRepository.findByEmail(normalizedEmail).isPresent()) {
            throw new BusinessRuleException("DUPLICATE_EMAIL", "User with this email already exists");
        }

        User user = new User();
        user.setName(normalizedName);
        user.setEmail(normalizedEmail);
        user.setPhone(dto.getPhone());
        user.setPassword(passwordEncoder.encode(normalizedPassword));
        user.setRole(validatedRole.name());

        User saved = userRepository.save(user);
        recordAudit(currentUser.getEmail(), "USER_CREATED", saved.getId(),
                "Created user " + saved.getEmail() + " (" + saved.getRole() + ")");
        return UserDTO.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public UserDTO login(String identifier, String password, String role) {
        String normalizedIdentifier = normalizeText(identifier);
        String normalizedPassword = password == null ? "" : password;
        UserRole requestedRole = UserRole.fromString(role);

        if (normalizedIdentifier.isBlank() || normalizedPassword.isBlank()) {
            throw new IllegalArgumentException("Username or email, password and role are required");
        }

        User user = userRepository.findByNameOrEmail(normalizedIdentifier)
                .orElseThrow(() -> new ResourceNotFoundException("Invalid username/email or password"));

        if (!passwordEncoder.matches(normalizedPassword, user.getPassword())) {
            throw new ResourceNotFoundException("Invalid username/email or password");
        }

        if (UserRole.fromString(user.getRole()) != requestedRole) {
            throw new ResourceNotFoundException("Selected role does not match the account role");
        }

        return UserDTO.fromEntity(user);
    }

    @Transactional(readOnly = true)
    public List<UserDTO> getAllUsers() {
        return userRepository.findAll()
                .stream()
                .map(UserDTO::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public UserDTO getUserById(Long id) {
        User currentUser = authenticatedUserProvider.getAuthenticatedUser();

        boolean isAdmin = UserRole.fromString(currentUser.getRole()) == UserRole.ADMIN;
        boolean isOwner = currentUser.getId().equals(id);

        if (!isAdmin && !isOwner) {
            throw new AccessDeniedException("You can only view your own account");
        }

        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + id));

        return UserDTO.fromEntity(user);
    }

    @Transactional
    public UserDTO updateUser(Long id, UserDTO dto) {
        User currentUser = authenticatedUserProvider.getAuthenticatedUser();

        boolean isAdmin = UserRole.fromString(currentUser.getRole()) == UserRole.ADMIN;
        boolean isOwner = currentUser.getId().equals(id);

        if (!isAdmin && !isOwner) {
            throw new AccessDeniedException("You can only update your own account");
        }

        User existing = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + id));

        String normalizedEmail = normalizeEmail(dto.getEmail());
        String normalizedName = normalizeText(dto.getName());

        if (normalizedName.isBlank() || normalizedEmail.isBlank()) {
            throw new IllegalArgumentException("Name and email are required");
        }

        userRepository.findByEmail(normalizedEmail)
                .ifPresent(otherUser -> {
                    if (!otherUser.getId().equals(id)) {
                        throw new BusinessRuleException("DUPLICATE_EMAIL", "User with this email already exists");
                    }
                });

        existing.setName(normalizedName);
        existing.setEmail(normalizedEmail);
        existing.setPhone(dto.getPhone());

        if (isAdmin && dto.getRole() != null && !dto.getRole().isBlank()) {
            existing.setRole(UserRole.fromString(dto.getRole()).name());
        }

        if (dto.getPassword() != null && !dto.getPassword().isBlank()) {
            existing.setPassword(passwordEncoder.encode(dto.getPassword()));
        }

        User updated = userRepository.save(existing);
        recordAudit(currentUser.getEmail(), "USER_UPDATED", updated.getId(),
                "Updated user " + updated.getEmail());
        return UserDTO.fromEntity(updated);
    }

    @Transactional
    public void deleteUser(Long id) {
        User currentUser = authenticatedUserProvider.getAuthenticatedUser();

        if (UserRole.fromString(currentUser.getRole()) != UserRole.ADMIN) {
            throw new AccessDeniedException("Only administrators can delete users");
        }

        if (currentUser.getId().equals(id)) {
            throw new BusinessRuleException("SELF_DELETE_FORBIDDEN", "Administrators cannot delete their own account");
        }

        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + id));

        String email = user.getEmail();
        userRepository.delete(user);
        recordAudit(currentUser.getEmail(), "USER_DELETED", id, "Deleted user " + email);
    }

    @Transactional(readOnly = true)
    public Long findUserIdByIdentifier(String identifier) {
        return userRepository.findIdByNameOrEmail(normalizeText(identifier))
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    public User getAuthenticatedUser() {
        return authenticatedUserProvider.getAuthenticatedUser();
    }

    @Transactional(readOnly = true)
    public UserDTO getCurrentUser() {
        return authenticatedUserProvider.findCurrentUser()
                .map(UserDTO::fromEntity)
                .orElse(null);
    }

    private void recordAudit(String actor, String action, Long entityId, String details) {
        if (auditLogDao != null) {
            auditLogDao.record(actor, action, "USER", entityId, details);
        }
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeText(String value) {
        return value == null ? "" : value.trim();
    }
}