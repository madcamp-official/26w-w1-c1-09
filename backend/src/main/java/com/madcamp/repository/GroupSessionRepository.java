package com.madcamp.repository;

import com.madcamp.entity.GroupSession;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupSessionRepository extends JpaRepository<GroupSession, String> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select s from GroupSession s where s.sessionId = :id")
    java.util.Optional<GroupSession> lockById(@org.springframework.data.repository.query.Param("id") String id);

    boolean existsByInviteCode(String inviteCode);

    java.util.Optional<GroupSession> findByInviteCode(String inviteCode);
}