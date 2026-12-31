package com.madcamp.repository;

import com.madcamp.entity.SwipeResponse;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SwipeResponseRepository extends JpaRepository<SwipeResponse, Long> {
    List<SwipeResponse> findBySessionId(String sessionId);
    List<SwipeResponse> findBySessionIdAndParticipantId(String sessionId, String participantId);
    List<SwipeResponse> findBySessionIdAndRound(String sessionId, int round);
}
