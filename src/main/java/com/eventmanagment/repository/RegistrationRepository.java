package com.eventmanagment.repository;

import com.eventmanagment.entity.Registration;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

@Repository
public interface RegistrationRepository extends JpaRepository<Registration, Long> {

    @Override
    @EntityGraph(attributePaths = {"event", "user"})
    List<Registration> findAll();

    @EntityGraph(attributePaths = {"event", "user"})
    List<Registration> findByEventId(Long eventId);

    @EntityGraph(attributePaths = {"event", "user"})
    List<Registration> findByUserId(Long userId);

    Optional<Registration> findByEventIdAndUserId(Long eventId, Long userId);

    @EntityGraph(attributePaths = {"event", "user"})
    @Query("SELECT r FROM Registration r WHERE r.event.organizer.id = :organizerId")
    List<Registration> findByEventOrganizerId(@Param("organizerId") Long organizerId);
}
