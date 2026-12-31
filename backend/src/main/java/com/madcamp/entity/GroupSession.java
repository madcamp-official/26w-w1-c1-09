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
        WAITING, ROUND1, ROUND2, DONE
    }

    @Id
    private String sessionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    private Long finalMenuId;
    private Double lat;
    private Double lng;
    private Integer radiusMeters;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public GroupSession(String sessionId) {
        this.sessionId = sessionId;
        this.status = Status.WAITING;
        this.createdAt = LocalDateTime.now();
    }

    public void changeStatus(Status status) {
        this.status = status;
    }

    public void setFinalMenu(Long finalMenuId) {
        this.finalMenuId = finalMenuId;
        this.status = Status.DONE;
    }

    public void setLocation(double lat, double lng, int radiusMeters) {
        this.lat = lat;
        this.lng = lng;
        this.radiusMeters = radiusMeters;
    }
}
