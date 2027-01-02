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
    @Column(unique = true)
    private String inviteCode;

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
    private String locationQuery;
    private Long proposalMenuId;
    private String rejectedProposalIds;
    private Boolean searchApproved;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public GroupSession(String sessionId, String inviteCode) {
        this.sessionId = sessionId;
        this.inviteCode = inviteCode;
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
        // 이전 결정/결과 상태가 추가 라운드에 남지 않게 한다.
        this.finalMenuId = null;
        this.finalSearchKeyword = null;
        this.matchType = null;
        this.recommendedVenueType = null;
        this.recommendationReason = null;
        this.propose(null);
        this.status = switch (round) {
            case 1 -> Status.ROUND1;
            case 2 -> Status.ROUND2;
            default -> Status.ROUND3;
        };
    }

    public void pauseForDecision(Long menuId, String searchKeyword, String venueType, String reason) {
        this.finalMenuId = menuId;
        this.finalSearchKeyword = searchKeyword;
        this.matchType = "ROUND_DECISION";
        this.recommendedVenueType = venueType;
        this.recommendationReason = reason;
        this.status = Status.DONE;
        this.propose(null);
        // 결정을 기다리는 동안 기존 방 코드는 유지하고 최종 완료 시 회수한다.
    }

    public void complete(Long finalMenuId, String finalSearchKeyword, String matchType,
                         String recommendedVenueType, String recommendationReason) {
        this.finalMenuId = finalMenuId;
        this.finalSearchKeyword = finalSearchKeyword;
        this.matchType = matchType;
        this.recommendedVenueType = recommendedVenueType;
        this.recommendationReason = recommendationReason;
        this.status = Status.DONE;
        this.inviteCode = null; // 종료 시 4자리 코드 회수
    }

    public void configure(String query, Double lat, Double lng, int radius) {
        this.locationQuery = query;
        this.lat = lat;
        this.lng = lng;
        this.radiusMeters = radius;
    }

    public void propose(Long menuId) {
        this.proposalMenuId = menuId;
        this.searchApproved = false;
    }

    public void rejectProposal() {
        if (proposalMenuId != null) {
            rejectedProposalIds = (rejectedProposalIds == null ? "" : rejectedProposalIds)
                    + proposalMenuId + ",";
        }
        propose(null);
    }

    public void approveSearch() { this.searchApproved = true; }

    public void setLocation(double lat, double lng, int radiusMeters) {
        this.lat = lat;
        this.lng = lng;
        this.radiusMeters = radiusMeters;
    }
}
