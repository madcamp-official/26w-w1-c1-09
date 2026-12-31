package com.madcamp.repository;

import com.madcamp.entity.SessionParticipant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SessionParticipantRepository extends JpaRepository<SessionParticipant, Long> {
    List<SessionParticipant> findBySessionId(String sessionId);
    Optional<SessionParticipant> findBySessionIdAndParticipantId(String sessionId, String participantId);
}
