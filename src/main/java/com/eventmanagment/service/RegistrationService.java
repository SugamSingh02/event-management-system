package com.eventmanagment.service;

import com.eventmanagment.dao.AuditLogDao;
import com.eventmanagment.dto.RegistrationDTO;
import com.eventmanagment.entity.Event;
import com.eventmanagment.entity.Registration;
import com.eventmanagment.entity.User;
import com.eventmanagment.exception.BusinessRuleException;
import com.eventmanagment.exception.ResourceNotFoundException;
import com.eventmanagment.model.RegistrationStatus;
import com.eventmanagment.model.UserRole;
import com.eventmanagment.repository.EventRepository;
import com.eventmanagment.repository.RegistrationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class RegistrationService {

    private final RegistrationRepository registrationRepository;
    private final EventRepository eventRepository;
    private final AuthenticatedUserProvider authenticatedUserProvider;
    private final AuditLogDao auditLogDao;

    @Autowired
    public RegistrationService(
            RegistrationRepository registrationRepository,
            EventRepository eventRepository,
            AuthenticatedUserProvider authenticatedUserProvider,
            AuditLogDao auditLogDao) {
        this.registrationRepository = registrationRepository;
        this.eventRepository = eventRepository;
        this.authenticatedUserProvider = authenticatedUserProvider;
        this.auditLogDao = auditLogDao;
    }

    public RegistrationService(
            RegistrationRepository registrationRepository,
            EventRepository eventRepository,
            AuthenticatedUserProvider authenticatedUserProvider) {
        this(registrationRepository, eventRepository, authenticatedUserProvider, null);
    }

    @Transactional
    public RegistrationDTO createRegistration(RegistrationDTO dto) {
        User currentUser = authenticatedUserProvider.getAuthenticatedUser();

        if (UserRole.fromString(currentUser.getRole()) != UserRole.ATTENDEE) {
            throw new AccessDeniedException("Only attendees can register for events");
        }

        Event event = eventRepository.findByIdForUpdate(dto.getEventId())
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + dto.getEventId()));

        Registration existing = registrationRepository
                .findByEventIdAndUserId(event.getId(), currentUser.getId())
                .orElse(null);

        if (existing != null && RegistrationStatus.fromString(existing.getStatus()).isConfirmed()) {
            throw new BusinessRuleException(
                    "DUPLICATE_REGISTRATION",
                    "User is already registered for this event"
            );
        }

        if (event.getAvailableSeats() <= 0) {
            throw new BusinessRuleException(
                    "EVENT_FULL",
                    "No available seats left for this event"
            );
        }

        Registration registration;
        if (existing != null && RegistrationStatus.fromString(existing.getStatus()).isCancelled()) {
            registration = existing;
            registration.setStatus(RegistrationStatus.CONFIRMED.name());
        } else {
            registration = new Registration(event, currentUser, RegistrationStatus.CONFIRMED.name());
        }

        Registration saved = registrationRepository.save(registration);
        event.setAvailableSeats(event.getAvailableSeats() - 1);
        eventRepository.save(event);

        recordAudit(currentUser.getEmail(), "REGISTRATION_CONFIRMED", saved.getId(),
                "Confirmed registration for event #" + event.getId());

        return RegistrationDTO.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public List<RegistrationDTO> getAllRegistrations() {
        User currentUser = authenticatedUserProvider.getAuthenticatedUser();
        UserRole role = UserRole.fromString(currentUser.getRole());

        List<Registration> registrations = switch (role) {
            case ADMIN -> registrationRepository.findAll();
            case ORGANIZER -> registrationRepository.findByEventOrganizerId(currentUser.getId());
            case ATTENDEE -> registrationRepository.findByUserId(currentUser.getId());
        };

        return registrations.stream()
                .map(RegistrationDTO::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RegistrationDTO> getRegistrationsByEventId(Long eventId) {
        User currentUser = authenticatedUserProvider.getAuthenticatedUser();
        UserRole role = UserRole.fromString(currentUser.getRole());

        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));

        switch (role) {
            case ADMIN -> { /* Admin can view registrations for any event */ }
            case ORGANIZER -> {
                if (event.getOrganizer() == null
                        || !event.getOrganizer().getId().equals(currentUser.getId())) {
                    throw new AccessDeniedException("You can only view registrations for your own events");
                }
            }
            case ATTENDEE -> throw new AccessDeniedException("Attendees cannot view all registrations for an event");
        }

        return registrationRepository.findByEventId(eventId)
                .stream()
                .map(RegistrationDTO::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RegistrationDTO> getRegistrationsByUserId(Long userId) {
        User currentUser = authenticatedUserProvider.getAuthenticatedUser();
        UserRole role = UserRole.fromString(currentUser.getRole());

        if (role != UserRole.ADMIN && !currentUser.getId().equals(userId)) {
            throw new AccessDeniedException("You can only view your own registrations");
        }

        return registrationRepository.findByUserId(userId)
                .stream()
                .map(RegistrationDTO::fromEntity)
                .toList();
    }

    @Transactional
    public void cancelRegistration(Long id) {
        User currentUser = authenticatedUserProvider.getAuthenticatedUser();
        UserRole role = UserRole.fromString(currentUser.getRole());

        Registration registration = registrationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Registration not found with id: " + id));

        Event registrationEvent = registration.getEvent();
        Event event = null;
        if (registrationEvent != null) {
            Long eventId = registrationEvent.getId();
            event = eventRepository.findByIdForUpdate(eventId)
                    .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + eventId));
        }

        boolean isAdmin = role == UserRole.ADMIN;
        boolean isOrganizer = role == UserRole.ORGANIZER
                && event != null
                && event.getOrganizer() != null
                && event.getOrganizer().getId().equals(currentUser.getId());
        boolean isOwner = registration.getUser() != null
                && registration.getUser().getId().equals(currentUser.getId());

        if (!isAdmin && !isOrganizer && !isOwner) {
            throw new AccessDeniedException("You do not have permission to cancel this registration");
        }

        RegistrationStatus currentStatus = RegistrationStatus.fromString(registration.getStatus());
        if (currentStatus.isCancelled()) {
            throw new BusinessRuleException("ALREADY_CANCELLED", "Registration is already cancelled");
        }

        if (event != null && currentStatus.isConfirmed()) {
            event.setAvailableSeats(event.getAvailableSeats() + 1);
            eventRepository.save(event);
        }

        registration.setStatus(RegistrationStatus.CANCELLED.name());
        registrationRepository.save(registration);

        recordAudit(currentUser.getEmail(), "REGISTRATION_CANCELLED", id,
                "Cancelled registration #" + id);
    }

    private void recordAudit(String actor, String action, Long entityId, String details) {
        if (auditLogDao != null) {
            auditLogDao.record(actor, action, "REGISTRATION", entityId, details);
        }
    }
}