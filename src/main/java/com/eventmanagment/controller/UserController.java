package com.eventmanagment.controller;

import com.eventmanagment.dao.AuditLogDao;
import com.eventmanagment.dto.LoginRequest;
import com.eventmanagment.dto.UserDTO;
import com.eventmanagment.model.UserRole;
import com.eventmanagment.service.LoginRateLimiter;
import com.eventmanagment.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final LoginRateLimiter loginRateLimiter;
    private final AuditLogDao auditLogDao;

    public UserController(
            UserService userService,
            AuthenticationManager authenticationManager,
            SecurityContextRepository securityContextRepository,
            LoginRateLimiter loginRateLimiter,
            AuditLogDao auditLogDao) {

        this.userService = userService;
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.loginRateLimiter = loginRateLimiter;
        this.auditLogDao = auditLogDao;
    }

    @GetMapping
    public List<UserDTO> getAllUsers() {
        return userService.getAllUsers();
    }

    @GetMapping("/{id}")
    public ResponseEntity<UserDTO> getUserById(@PathVariable Long id) {
        return ResponseEntity.ok(userService.getUserById(id));
    }

    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser() {
        UserDTO user = userService.getCurrentUser();
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(user);
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {

        String clientIp = httpRequest.getRemoteAddr();
        if (!loginRateLimiter.allowRequest(clientIp)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("message", "Too many login attempts. Please wait a minute and try again."));
        }

        String identifier = request.resolvedIdentifier();
        String password = request.password();
        String role = request.role();

        if (identifier.isBlank() || password == null || password.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Identifier and password are required"));
        }

        try {
            Authentication authentication =
                    authenticationManager.authenticate(
                            new UsernamePasswordAuthenticationToken(
                                    identifier,
                                    password
                            )
                    );

            if (role != null && !role.isBlank()) {
                UserRole requestedRole = UserRole.fromString(role);

                boolean roleMatches = authentication.getAuthorities()
                        .stream()
                        .anyMatch(authority ->
                                authority.getAuthority()
                                        .equals(requestedRole.authority()));

                if (!roleMatches) {
                    SecurityContextHolder.clearContext();

                    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                            .body(Map.of(
                                    "message",
                                    "Selected role does not match the account role"
                            ));
                }
            }

            SecurityContext context =
                    SecurityContextHolder.createEmptyContext();

            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);

            securityContextRepository.saveContext(
                    context,
                    httpRequest,
                    httpResponse
            );

            Long userId =
                    userService.findUserIdByIdentifier(identifier);

            UserDTO loggedIn = userService.getUserById(userId);
            auditLogDao.record(loggedIn.getEmail(), "USER_LOGIN", "USER", userId,
                    "Logged in as " + loggedIn.getRole());

            return ResponseEntity.ok(loggedIn);

        } catch (BadCredentialsException ex) {
            auditLogDao.record(identifier, "USER_LOGIN_FAILED", "USER", null,
                    "Invalid credentials from " + clientIp);

            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of(
                            "message",
                            "Invalid username/email or password"
                    ));
        }
    }
    @PostMapping("/register")
    public ResponseEntity<UserDTO> register(
            @Valid @RequestBody UserDTO dto) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(userService.registerUser(dto));
    }

    @PostMapping
    public ResponseEntity<UserDTO> createUser(
            @Valid @RequestBody UserDTO dto) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(userService.createUser(dto));
    }

    @PutMapping("/{id}")
    public ResponseEntity<UserDTO> updateUser(
            @PathVariable Long id,
            @Valid @RequestBody UserDTO dto) {

        return ResponseEntity.ok(
                userService.updateUser(id, dto)
        );
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteUser(
            @PathVariable Long id) {

        userService.deleteUser(id);
        return ResponseEntity.noContent().build();
    }
}