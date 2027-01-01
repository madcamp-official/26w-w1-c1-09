package com.madcamp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GroupSession {

    public enum Status {
        WAITING, ROUND1, ROUND2, ROUND3, DONE
    }

    @Id
    private String sessionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private int currentRound;

    private String hostParticipantId;
    private Long finalMenuId;
    private String finalSearchKeyword;
    private String matchType;
    private String recommendedVenueType;

    @Column(length = 500)
    private String recommendationReason;

    private Double lat;
    private Double lng;
    private Integer radiusMeters;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public GroupSession(String sessionId) {
        this.sessionId = sessionId;
        this.status = Status.WAITING;
        this.currentRound = 0;
        this.createdAt = LocalDateTime.now();
    }

    public void assignHostIfAbsent(String participantId) {
        if (this.hostParticipantId == null || this.hostParticipantId.isBlank()) {
            this.hostParticipantId = participantId;
        }
    }

    public void startRound(int round) {
        this.currentRound = round;
        this.status = switch (round) {
            case 1 -> Status.ROUND1;
            case 2 -> Status.ROUND2;
            case 3 -> Status.ROUND3;
            default -> throw new IllegalArgumentException("지원하지 않는 라운드입니다: " + round);
        };
    }

    public void complete(Long finalMenuId, String finalSearchKeyword, String matchType,
                         String recommendedVenueType, String recommendationReason) {
        this.finalMenuId = finalMenuId;
        this.finalSearchKeyword = finalSearchKeyword;
        this.matchType = matchType;
        this.recommendedVenueType = recommendedVenueType;
        this.recommendationReason = recommendationReason;
        this.status = Status.DONE;
    }

    public void setLocation(double lat, double lng, int radiusMeters) {
        this.lat = lat;
        this.lng = lng;
        this.radiusMeters = radiusMeters;
    }
}
