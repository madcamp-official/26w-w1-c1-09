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

@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"session_id", "round", "card_order"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SessionRoundCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false)
    private String sessionId;

    @Column(nullable = false)
    private int round;

    @Column(name = "card_order", nullable = false)
    private int cardOrder;

    @Column(name = "menu_id", nullable = false)
    private Long menuId;

    @Column(length = 255)
    private String selectionReason;

    public SessionRoundCard(String sessionId, int round, int cardOrder, Long menuId, String selectionReason) {
        this.sessionId = sessionId;
        this.round = round;
        this.cardOrder = cardOrder;
        this.menuId = menuId;
        this.selectionReason = selectionReason;
    }
}
