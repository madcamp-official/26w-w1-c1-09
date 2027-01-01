package com.madcamp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"session_id", "participant_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SessionParticipant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false)
    private String sessionId;

    @Column(name = "participant_id", nullable = false)
    private String participantId;

    @Column(nullable = false)
    private String nickname;

    @Column(nullable = false)
    private String allergens;

    private String userKey;
    private String actionToken;
    private Long agreedProposalId;
    public void agree(Long menuId) { this.agreedProposalId = menuId; }

    @Column(nullable = false)
    private LocalDateTime joinedAt;

    public SessionParticipant(String sessionId, String participantId, String nickname, String allergens, String userKey) {
        this.sessionId = sessionId;
        this.participantId = participantId;
        this.nickname = nickname;
        this.allergens = (allergens == null) ? "" : allergens;
        this.userKey = (userKey == null || userKey.isBlank()) ? null : userKey.trim();
        this.joinedAt = LocalDateTime.now();
        this.actionToken = java.util.UUID.randomUUID().toString();
    }

    public void updateInfo(String nickname, String allergens, String userKey) {
        this.nickname = nickname;
        this.allergens = (allergens == null) ? "" : allergens;
        if (userKey != null && !userKey.isBlank()) {
            this.userKey = userKey.trim();
        }
    }
}
