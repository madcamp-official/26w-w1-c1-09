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
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"session_id", "participant_id", "menu_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SwipeResponse {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false)
    private String sessionId;

    @Column(name = "participant_id", nullable = false)
    private String participantId;

    @Column(name = "menu_id", nullable = false)
    private Long menuId;

    @Column(name = "swipe_round", nullable = false)
    private int round;

    @Column(nullable = false)
    private boolean liked;

    @Column(nullable = false)
    private LocalDateTime respondedAt;

    public SwipeResponse(String sessionId, String participantId, Long menuId, int round, boolean liked) {
        this.sessionId = sessionId;
        this.participantId = participantId;
        this.menuId = menuId;
        this.round = round;
        this.liked = liked;
        this.respondedAt = LocalDateTime.now();
    }

    public void updateLiked(int round, boolean liked) {
        this.round = round;
        this.liked = liked;
        this.respondedAt = LocalDateTime.now();
    }
}
