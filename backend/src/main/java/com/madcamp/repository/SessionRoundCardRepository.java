package com.madcamp.repository;

import com.madcamp.entity.SessionRoundCard;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SessionRoundCardRepository extends JpaRepository<SessionRoundCard, Long> {
    List<SessionRoundCard> findBySessionIdOrderByRoundAscCardOrderAsc(String sessionId);
    List<SessionRoundCard> findBySessionIdAndRoundOrderByCardOrderAsc(String sessionId, int round);
    boolean existsBySessionIdAndRound(String sessionId, int round);
}
