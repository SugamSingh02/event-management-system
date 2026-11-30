package com.eventmanagment.service;

import com.eventmanagment.dto.EventDTO;
import com.eventmanagment.dto.RegistrationDTO;
import com.eventmanagment.entity.Event;
import com.eventmanagment.entity.Registration;
import com.eventmanagment.entity.User;
import com.eventmanagment.exception.BusinessRuleException;
import com.eventmanagment.repository.EventRepository;
import com.eventmanagment.repository.RegistrationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EventAndRegistrationServiceTest {

    @Test
    void updateEventShouldRejectCapacityBelowBookedSeats() {
        EventRepository eventRepo = mock(EventRepository.class);
        AuthenticatedUserProvider authProvider = mock(AuthenticatedUserProvider.class);

        User organizer = new User("Org", "org@event.com", "+91 90000 00010", "ORGANIZER");
        organizer.setId(10L);

        Event existing = new Event("Conf", "Desc", "Hall A", LocalDateTime.now().plusDays(10), 10);
        existing.setId(1L);
        existing.setOrganizer(organizer);
        existing.setAvailableSeats(4); // 6 seats already booked

        when(eventRepo.findByIdForUpdate(1L)).thenReturn(Optional.of(existing));
        when(authProvider.getAuthenticatedUser()).thenReturn(organizer);

        EventService service = new EventService(eventRepo, authProvider);

        EventDTO updateDto = new EventDTO();
        updateDto.setTitle("Conf Updated");
        updateDto.setDescription("Desc");
        updateDto.setLocation("Hall A");
        updateDto.setEventDate(LocalDateTime.now().plusDays(15));
        updateDto.setCapacity(5); // less than 6 booked

        assertThatThrownBy(() -> service.updateEvent(1L, updateDto))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Capacity cannot be less");
    }

    @Test
    void createRegistrationShouldReactivateCancelledRegistrationAndDecrementSeats() {
        RegistrationRepository regRepo = mock(RegistrationRepository.class);
        EventRepository eventRepo = mock(EventRepository.class);
        AuthenticatedUserProvider authProvider = mock(AuthenticatedUserProvider.class);

        User attendee = new User("Attendee", "att@event.com", "+91 90000 00020", "ATTENDEE");
        attendee.setId(20L);

        Event event = new Event("Workshop", "Hands-on", "Lab", LocalDateTime.now().plusDays(5), 10);
        event.setId(5L);
        event.setAvailableSeats(3);

        Registration cancelled = new Registration(event, attendee, "CANCELLED");
        cancelled.setId(99L);

        when(authProvider.getAuthenticatedUser()).thenReturn(attendee);
        when(eventRepo.findByIdForUpdate(5L)).thenReturn(Optional.of(event));
        when(regRepo.findByEventIdAndUserId(5L, 20L)).thenReturn(Optional.of(cancelled));
        when(regRepo.save(any(Registration.class))).thenAnswer(inv -> inv.getArgument(0));
        when(eventRepo.save(any(Event.class))).thenAnswer(inv -> inv.getArgument(0));

        RegistrationService service = new RegistrationService(regRepo, eventRepo, authProvider);
        RegistrationDTO request = new RegistrationDTO();
        request.setEventId(5L);

        RegistrationDTO result = service.createRegistration(request);

        assertThat(result.getStatus()).isEqualTo("CONFIRMED");
        assertThat(event.getAvailableSeats()).isEqualTo(2);
    }

    @Test
    void createRegistrationShouldRejectOrganizerRole() {
        RegistrationRepository regRepo = mock(RegistrationRepository.class);
        EventRepository eventRepo = mock(EventRepository.class);
        AuthenticatedUserProvider authProvider = mock(AuthenticatedUserProvider.class);

        User organizer = new User("Org", "org@event.com", "+91 90000 00010", "ORGANIZER");
        organizer.setId(10L);

        when(authProvider.getAuthenticatedUser()).thenReturn(organizer);

        RegistrationService service = new RegistrationService(regRepo, eventRepo, authProvider);
        RegistrationDTO request = new RegistrationDTO();
        request.setEventId(1L);

        assertThatThrownBy(() -> service.createRegistration(request))
                .isInstanceOf(AccessDeniedException.class);
    }
}
