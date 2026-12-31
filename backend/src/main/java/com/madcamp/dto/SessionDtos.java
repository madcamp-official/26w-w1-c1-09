package com.madcamp.dto;

import java.util.List;

public final class SessionDtos {

    private SessionDtos() {
    }

    public record SessionCreateResponse(
            String sessionId,
            String status
    ) {
    }

    public record JoinRequest(
            String participantId, // 재입장 시 기존 ID 전달, 신규면 null/생략
            String nickname,
            List<String> allergens // 예: ["달걀", "갑각류"]
    ) {
    }

    public record JoinResponse(
            String sessionId,
            String participantId,
            String nickname,
            List<String> allergens
    ) {
    }

    public record ParticipantSummary(
            String participantId,
            String nickname,
            List<String> allergens,
            boolean round1Done,
            boolean round2Done
    ) {
    }

    public record SessionStatusResponse(
            String sessionId,
            String status,
            int participantCount,
            List<ParticipantSummary> participants,
            Long finalMenuId
    ) {
    }

    public record MenuCardDto(
            Long id,
            String name,
            String category,
            String carbType,
            List<String> tastes,
            List<String> ingredients,
            String cooking,
            List<String> allergens,
            String imageUrl,
            String selectionReason
    ) {
    }

    public record CardsResponse(
            String sessionId,
            int round,
            List<String> appliedAllergens,
            List<MenuCardDto> cards
    ) {
    }

    public record SwipeItem(
            Long menuId,
            boolean liked
    ) {
    }

    public record SwipeBatchRequest(
            String participantId,
            int round,
            List<SwipeItem> responses
    ) {
    }

    public record SwipeBatchResponse(
            String sessionId,
            String participantId,
            int round,
            int savedCount
    ) {
    }

    public record ResultResponse(
            String sessionId,
            String matchType, // UNANIMOUS | COMPROMISE | NO_MATCH
            String reason,
            int totalParticipants,
            int respondedParticipants,
            List<String> appliedAllergens,
            MenuCardDto recommendedMenu,
            List<MenuCardDto> alternatives
    ) {
    }
}