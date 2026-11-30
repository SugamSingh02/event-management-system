package com.eventmanagment.service;

import com.eventmanagment.dao.AuditLogDao;
import com.eventmanagment.dto.EventDTO;
import com.eventmanagment.entity.Event;
import com.eventmanagment.entity.User;
import com.eventmanagment.exception.BusinessRuleException;
import com.eventmanagment.exception.ResourceNotFoundException;
import com.eventmanagment.model.UserRole;
import com.eventmanagment.repository.EventRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class EventService {

    private final EventRepository eventRepository;
    private final AuthenticatedUserProvider authenticatedUserProvider;
    private final AuditLogDao auditLogDao;

    @Autowired
    public EventService(
            EventRepository eventRepository,
            AuthenticatedUserProvider authenticatedUserProvider,
            AuditLogDao auditLogDao) {
        this.eventRepository = eventRepository;
        this.authenticatedUserProvider = authenticatedUserProvider;
        this.auditLogDao = auditLogDao;
    }

    public EventService(
            EventRepository eventRepository,
            AuthenticatedUserProvider authenticatedUserProvider) {
        this(eventRepository, authenticatedUserProvider, null);
    }

    @Transactional
    public EventDTO createEvent(EventDTO dto) {
        User currentUser = authenticatedUserProvider.getAuthenticatedUser();
        UserRole role = UserRole.fromString(currentUser.getRole());

        if (!role.canManageEvents()) {
            throw new AccessDeniedException("Only administrators and organizers can create events");
        }

        Event event = new Event();
        event.setTitle(dto.getTitle().trim());
        event.setDescription(dto.getDescription().trim());
        event.setLocation(dto.getLocation().trim());
        event.setEventDate(dto.getEventDate());
        event.setCapacity(dto.getCapacity());
        event.setAvailableSeats(dto.getCapacity());
        event.setOrganizer(currentUser);

        Event saved = eventRepository.save(event);
        recordAudit(currentUser.getEmail(), "EVENT_CREATED", saved.getId(),
                "Created event '" + saved.getTitle() + "' (capacity=" + saved.getCapacity() + ")");
        return EventDTO.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public List<EventDTO> getAllEvents() {
        return eventRepository.findAll()
                .stream()
                .map(EventDTO::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public EventDTO getEventById(Long id) {
        Event event = eventRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + id));
        return EventDTO.fromEntity(event);
    }

    @Transactional
    public EventDTO updateEvent(Long id, EventDTO dto) {
        Event existing = eventRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + id));

        User currentUser = authenticatedUserProvider.getAuthenticatedUser();
        checkEventOwnership(existing, currentUser);

        existing.setTitle(dto.getTitle().trim());
        existing.setDescription(dto.getDescription().trim());
        existing.setLocation(dto.getLocation().trim());
        existing.setEventDate(dto.getEventDate());

        int newCapacity = dto.getCapacity();
        int alreadyBooked = existing.getCapacity() - existing.getAvailableSeats();

        if (newCapacity < alreadyBooked) {
            throw new BusinessRuleException(
                    "CAPACITY_BELOW_BOOKED",
                    "Capacity cannot be less than the number of existing registrations"
            );
        }

        existing.setCapacity(newCapacity);
        existing.setAvailableSeats(newCapacity - alreadyBooked);

        Event updated = eventRepository.save(existing);
        recordAudit(currentUser.getEmail(), "EVENT_UPDATED", updated.getId(),
                "Updated event '" + updated.getTitle() + "' (capacity=" + updated.getCapacity() + ")");
        return EventDTO.fromEntity(updated);
    }

    @Transactional
    public void deleteEvent(Long id) {
        Event event = eventRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + id));

        User currentUser = authenticatedUserProvider.getAuthenticatedUser();
        checkEventOwnership(event, currentUser);

        String title = event.getTitle();
        eventRepository.delete(event);
        recordAudit(currentUser.getEmail(), "EVENT_DELETED", id,
                "Deleted event '" + title + "'");
    }

    private void checkEventOwnership(Event event, User currentUser) {
        UserRole role = UserRole.fromString(currentUser.getRole());

        if (role == UserRole.ADMIN) {
            return;
        }

        if (role != UserRole.ORGANIZER) {
            throw new AccessDeniedException("You do not have permission to manage events");
        }

        if (event.getOrganizer() == null
                || !event.getOrganizer().getId().equals(currentUser.getId())) {
            throw new AccessDeniedException("You can only manage your own events");
        }
    }

    private void recordAudit(String actor, String action, Long entityId, String details) {
        if (auditLogDao != null) {
            auditLogDao.record(actor, action, "EVENT", entityId, details);
        }
    }
}