package com.madcamp.dto;

import java.util.List;

public final class SessionDtos {

    private SessionDtos() {
    }

    public record SessionCreateResponse(
            String sessionId,
            String inviteCode,
            String status
    ) {
    }

    public record JoinRequest(
            String participantId, // 재입장 시 기존 ID 전달, 신규면 null/생략
            String nickname,
            List<String> allergens, // 예: ["달걀", "갑각류"]
            String actionToken,
            String userKey // 선택: 브라우저 localStorage UUID (추후 취향 누적용)
    ) {
    }

    public record JoinResponse(
            String sessionId,
            String participantId,
            String nickname,
            List<String> allergens,
            boolean isHost,
            String userKey,
            String actionToken
    ) {
    }

    public record DecisionRequest(String participantId, String actionToken, int round, String choice) {}

    public record HostActionRequest(
            String participantId, String actionToken
    ) {
    }

    public record SettingsRequest(String participantId, String actionToken, String location, Double lat, Double lng, Integer radiusMeters) {}
    public record KickRequest(String participantId, String actionToken, String targetParticipantId) {}
    public record ProposalRequest(String participantId, String actionToken, Long menuId) {}

    public record ParticipantSummary(
            String participantId,
            String nickname,
            List<String> allergens,
            boolean isHost,
            boolean round1Done,
            boolean round2Done,
            boolean round3Done,
            boolean currentRoundDone,
            Long agreedProposalId,
            boolean superLikeUsed
    ) {
        public ParticipantSummary(
                String participantId,
                String nickname,
                List<String> allergens,
                boolean isHost,
                boolean round1Done,
                boolean round2Done,
                boolean round3Done,
                boolean currentRoundDone,
                Long agreedProposalId
        ) {
            this(participantId, nickname, allergens, isHost, round1Done, round2Done, round3Done, currentRoundDone, agreedProposalId, false);
        }
    }

    public record SessionStatusResponse(
            String sessionId,
            String inviteCode,
            String status,
            int currentRound,
            String hostParticipantId,
            int participantCount,
            int currentRoundDoneCount,
            List<ParticipantSummary> participants,
            Long finalMenuId,
            String finalSearchKeyword,
            String matchType,
            String location,
            Double lat,
            Double lng,
            Integer radiusMeters,
            boolean searchApproved,
            MenuCardDto proposal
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
            List<String> venueTypes,
            String searchKeyword,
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
            boolean liked,
            Boolean superLiked
    ) {
        public SwipeItem(Long menuId, boolean liked) {
            this(menuId, liked, false);
        }

        public boolean isSuperLiked() {
            return Boolean.TRUE.equals(superLiked);
        }
    }

    public record SwipeBatchRequest(
            String participantId,
            String actionToken,
            int round,
            List<SwipeItem> responses,
            Boolean finishOnSuperLike
    ) {
        public SwipeBatchRequest(String participantId, String actionToken, int round, List<SwipeItem> responses) {
            this(participantId, actionToken, round, responses, false);
        }
    }

    public record SwipeBatchResponse(
            String sessionId,
            String participantId,
            int round,
            int savedCount,
            String sessionStatus,
            int currentRound,
            boolean roundAdvanced
    ) {
    }

    public record RoundDecision(
            int round,
            int maxRounds,
            int nextCardCount,
            boolean canContinue,
            boolean canSplit,
            boolean fullSingleAvailable
    ) {
    }

    public record ResultResponse(
            String sessionId,
            String matchType, // UNANIMOUS | VENUE_COMPROMISE | GROUP_SPLIT | ROUND_DECISION | COMPROMISE | NO_MATCH
            String reason,
            String searchKeyword,
            String recommendedVenueType,
            List<String> matchedMenuNames,
            int totalParticipants,
            int respondedParticipants,
            List<String> appliedAllergens,
            MenuCardDto recommendedMenu,
            List<MenuCardDto> alternatives,
            RoundDecision roundDecision
    ) {
        public ResultResponse(String sessionId, String matchType, String reason, String searchKeyword,
                              String recommendedVenueType, List<String> matchedMenuNames, int totalParticipants,
                              int respondedParticipants, List<String> appliedAllergens,
                              MenuCardDto recommendedMenu, List<MenuCardDto> alternatives) {
            this(sessionId, matchType, reason, searchKeyword, recommendedVenueType, matchedMenuNames,
                    totalParticipants, respondedParticipants, appliedAllergens, recommendedMenu, alternatives, null);
        }
    }
}
