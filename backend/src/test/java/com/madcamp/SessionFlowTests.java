package com.madcamp;

import com.madcamp.dto.SessionDtos.*;
import com.madcamp.service.SessionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:picknic-flow;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "kakao.rest-api-key="
})
class SessionFlowTests {
    @Autowired SessionService sessions;

    @Test
    void hostAndGuestShareLocationButOnlyHostCanKickOrStart() {
        String id = sessions.createSession().sessionId();
        var host = sessions.joinSession(id, new JoinRequest(null, "호스트", List.of("밀"), null, null));
        var guest = sessions.joinSession(id, new JoinRequest(null, "친구", List.of("달걀"), null, null));
        assertTrue(host.isHost());
        assertFalse(guest.isHost());
        assertNotNull(host.actionToken());
        assertNotEquals(host.actionToken(), guest.actionToken());
        assertEquals(403, assertThrows(ResponseStatusException.class, () ->
                sessions.startSession(id, new HostActionRequest(host.participantId(), guest.actionToken())))
                .getStatusCode().value());
        var configured = sessions.settings(id,
                new SettingsRequest(host.participantId(), host.actionToken(), "KAIST", 36.37, 127.36, 1000));
        assertEquals("KAIST", configured.location());
        assertEquals(1000, sessions.getSessionStatus(id).radiusMeters());
        assertEquals(403, assertThrows(ResponseStatusException.class, () ->
                sessions.kick(id, new KickRequest(guest.participantId(), guest.actionToken(), host.participantId())))
                .getStatusCode().value());
        var afterKick = sessions.kick(id,
                new KickRequest(host.participantId(), host.actionToken(), guest.participantId()));
        assertEquals(1, afterKick.participantCount());
        assertEquals(403, assertThrows(ResponseStatusException.class, () ->
                sessions.joinSession(id, new JoinRequest(guest.participantId(), "친구", List.of(), guest.actionToken(), null)))
                .getStatusCode().value());
    }

    @Test
    void resultCannotFinalizeActiveSessionAndHostCanFinish() {
        String id = sessions.createSession().sessionId();
        var host = sessions.joinSession(id, new JoinRequest(null, "호스트", List.of(), null, null));
        var auth = new HostActionRequest(host.participantId(), host.actionToken());
        sessions.startSession(id, auth);
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> sessions.getResult(id)).getStatusCode().value());
        var cards = sessions.getCards(id, 1).cards();
        assertFalse(cards.isEmpty());
        sessions.submitSwipes(id, new SwipeBatchRequest(host.participantId(), host.actionToken(), 1,
                List.of(new SwipeItem(cards.get(0).id(), true))));
        assertEquals("DONE", sessions.finish(id, auth).status());
        assertEquals("UNANIMOUS", sessions.getResult(id).matchType());
        assertTrue(sessions.approve(id, auth).searchApproved());
    }

    @Test
    void nextRoundTargetsAllDislikeParticipantUntilTheyFindOneLikedMenu() {
        String id = sessions.createSession().sessionId();
        var host = sessions.joinSession(id, new JoinRequest(null, "호스트", List.of(), null, null));
        var guest = sessions.joinSession(id, new JoinRequest(null, "친구", List.of("갑각류"), null, null));
        sessions.startSession(id, new HostActionRequest(host.participantId(), host.actionToken()));
        var first = sessions.getCards(id, 1).cards();
        assertEquals(5, first.size());

        Long hostLiked = first.get(0).id();
        sessions.submitSwipes(id, new SwipeBatchRequest(host.participantId(), host.actionToken(), 1,
                first.stream().map(c -> new SwipeItem(c.id(), c.id().equals(hostLiked))).toList()));
        var afterFirst = sessions.submitSwipes(id, new SwipeBatchRequest(guest.participantId(), guest.actionToken(), 1,
                first.stream().map(c -> new SwipeItem(c.id(), false)).toList()));
        assertEquals(2, afterFirst.currentRound());

        var second = sessions.getCards(id, 2).cards();
        String reason = "아직 선택하지 못한 취향 맞춤 탐색";
        assertEquals(5, second.size());
        assertEquals(3L, second.stream().filter(c -> reason.equals(c.selectionReason())).count());
        var ids = new HashSet<Long>();
        first.forEach(c -> assertTrue(ids.add(c.id())));
        second.forEach(c -> {
            assertTrue(ids.add(c.id()));
            assertFalse(c.allergens().contains("갑각류"));
        });

        Long guestLiked = second.get(0).id();
        sessions.submitSwipes(id, new SwipeBatchRequest(host.participantId(), host.actionToken(), 2,
                second.stream().map(c -> new SwipeItem(c.id(), false)).toList()));
        var afterSecond = sessions.submitSwipes(id, new SwipeBatchRequest(guest.participantId(), guest.actionToken(), 2,
                second.stream().map(c -> new SwipeItem(c.id(), c.id().equals(guestLiked))).toList()));
        assertEquals(2, afterSecond.currentRound());
        assertEquals("DONE", afterSecond.sessionStatus());
        assertEquals("ROUND_DECISION", sessions.getResult(id).matchType());
        assertTrue(sessions.getResult(id).roundDecision().canContinue());
        assertEquals(3, sessions.decideRound(id,
                new DecisionRequest(host.participantId(), host.actionToken(), 2, "CONTINUE")).currentRound());
        var third = sessions.getCards(id, 3).cards();
        assertEquals(5, third.size());
        assertFalse(third.stream().anyMatch(c -> reason.equals(c.selectionReason())));
        third.forEach(c -> {
            assertTrue(ids.add(c.id()));
            assertFalse(c.allergens().contains("갑각류"));
        });
    }

    @Test
    void soloWithNoLikesGetsAnEntireExplorationRound() {
        String id = sessions.createSession().sessionId();
        var solo = sessions.joinSession(id, new JoinRequest(null, "혼자", List.of(), null, null));
        sessions.startSession(id, new HostActionRequest(solo.participantId(), solo.actionToken()));
        var first = sessions.getCards(id, 1).cards();
        var next = sessions.submitSwipes(id, new SwipeBatchRequest(solo.participantId(), solo.actionToken(), 1,
                first.stream().map(c -> new SwipeItem(c.id(), false)).toList()));
        assertEquals(2, next.currentRound());
        var second = sessions.getCards(id, 2).cards();
        assertEquals(5, second.size());
        assertTrue(second.stream().allMatch(c -> "아직 선택하지 못한 취향 맞춤 탐색".equals(c.selectionReason())));
    }

    @Test
    void soloStarFinishesImmediatelyWithoutRatingRemainingCards() {
        String id = sessions.createSession().sessionId();
        var solo = sessions.joinSession(id, new JoinRequest(null, "나", List.of(), null, null));
        sessions.startSession(id, new HostActionRequest(solo.participantId(), solo.actionToken()));
        var cards = sessions.getCards(id, 1).cards();
        assertEquals(5, cards.size());
        var ordinary = sessions.submitSwipes(id, new SwipeBatchRequest(solo.participantId(), solo.actionToken(), 1,
                List.of(new SwipeItem(cards.get(0).id(), true)), true));
        assertEquals("ROUND1", ordinary.sessionStatus());
        Long selected = cards.get(1).id();
        var star = sessions.submitSwipes(id, new SwipeBatchRequest(solo.participantId(), solo.actionToken(), 1,
                List.of(new SwipeItem(selected, false, true)), true));
        assertEquals("DONE", star.sessionStatus());
        assertEquals(1, star.currentRound());
        assertEquals(1, star.savedCount());
        assertTrue(star.roundAdvanced());
        var result = sessions.getResult(id);
        assertEquals("UNANIMOUS", result.matchType());
        assertEquals(selected, result.recommendedMenu().id());
        var status = sessions.getSessionStatus(id);
        assertEquals(1, status.currentRoundDoneCount());
        assertTrue(status.participants().get(0).superLikeUsed());
        assertEquals(409, assertThrows(ResponseStatusException.class, () ->
                sessions.submitSwipes(id, new SwipeBatchRequest(solo.participantId(), solo.actionToken(), 1,
                        List.of(new SwipeItem(cards.get(2).id(), true)), true))).getStatusCode().value());
    }

    @Test
    void groupStarCannotFinishRoundEvenWhenSoloFlagIsSent() {
        String id = sessions.createSession().sessionId();
        var host = sessions.joinSession(id, new JoinRequest(null, "방장", List.of(), null, null));
        sessions.joinSession(id, new JoinRequest(null, "친구", List.of(), null, null));
        sessions.startSession(id, new HostActionRequest(host.participantId(), host.actionToken()));
        var cards = sessions.getCards(id, 1).cards();
        var star = sessions.submitSwipes(id, new SwipeBatchRequest(host.participantId(), host.actionToken(), 1,
                List.of(new SwipeItem(cards.get(0).id(), true, true)), true));
        assertEquals("ROUND1", star.sessionStatus());
        assertFalse(star.roundAdvanced());
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> sessions.getResult(id)).getStatusCode().value());
    }

    @Test
    void oldOrGroupClientStarWithoutFinishFlagPreservesRound() {
        String id = sessions.createSession().sessionId();
        var host = sessions.joinSession(id, new JoinRequest(null, "방장", List.of(), null, null));
        sessions.startSession(id, new HostActionRequest(host.participantId(), host.actionToken()));
        var cards = sessions.getCards(id, 1).cards();
        var star = sessions.submitSwipes(id, new SwipeBatchRequest(host.participantId(), host.actionToken(), 1,
                List.of(new SwipeItem(cards.get(0).id(), true, true))));
        assertEquals("ROUND1", star.sessionStatus());
        assertFalse(star.roundAdvanced());
    }

    @Test
    void soloAllDislikesResultIsNoMatchOnServer() {
        String id = sessions.createSession().sessionId();
        var solo = sessions.joinSession(id, new JoinRequest(null, "나", List.of(), null, null));
        sessions.startSession(id, new HostActionRequest(solo.participantId(), solo.actionToken()));
        var cards = sessions.getCards(id, 1).cards();
        sessions.submitSwipes(id, new SwipeBatchRequest(solo.participantId(), solo.actionToken(), 1,
                cards.stream().map(c -> new SwipeItem(c.id(), false)).toList()));
        // Explicit host finish, also used by a resumed session; no browser-local votes required.
        sessions.finish(id, new HostActionRequest(solo.participantId(), solo.actionToken()));
        var result = sessions.getResult(id);
        assertEquals("NO_MATCH", result.matchType());
        assertNull(result.recommendedMenu());
    }

    @Test
    void checkpointRequiresHostDecisionAndRejectsStaleOrUnavailableActions() {
        var created = sessions.createSession();
        String id = created.sessionId();
        var host = sessions.joinSession(id, new JoinRequest(null, "방장", List.of(), null, null));
        var guest = sessions.joinSession(id, new JoinRequest(null, "친구", List.of(), null, null));
        var auth = new HostActionRequest(host.participantId(), host.actionToken());
        sessions.startSession(id, auth);

        allDislike(id, host, guest, 1);
        allDislike(id, host, guest, 2);
        var paused = sessions.getSessionStatus(id);
        assertEquals("DONE", paused.status());
        assertEquals("ROUND_DECISION", paused.matchType());
        assertEquals(created.inviteCode(), paused.inviteCode());
        assertFalse(paused.searchApproved());
        var decision = sessions.getResult(id).roundDecision();
        assertNotNull(decision);
        assertEquals(5, decision.nextCardCount());
        assertTrue(decision.canContinue());
        assertFalse(decision.canSplit());
        assertFalse(decision.fullSingleAvailable());

        assertEquals(403, assertThrows(ResponseStatusException.class, () ->
                sessions.decideRound(id, new DecisionRequest(guest.participantId(), guest.actionToken(), 2, "CONTINUE")))
                .getStatusCode().value());
        assertEquals(409, assertThrows(ResponseStatusException.class, () ->
                sessions.decideRound(id, new DecisionRequest(host.participantId(), host.actionToken(), 1, "CONTINUE")))
                .getStatusCode().value());
        assertEquals(409, assertThrows(ResponseStatusException.class, () ->
                sessions.decideRound(id, new DecisionRequest(host.participantId(), host.actionToken(), 2, "SPLIT")))
                .getStatusCode().value());
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> sessions.approve(id, auth))
                .getStatusCode().value());

        var together = sessions.decideRound(id, new DecisionRequest(host.participantId(), host.actionToken(), 2, "TOGETHER"));
        assertEquals("DONE", together.status());
        assertNotEquals("ROUND_DECISION", together.matchType());
        assertNull(together.inviteCode());
        assertNull(sessions.getResult(id).roundDecision());
    }

    @Test
    void groupCanRequestTwoMoreRoundsButCannotExceedTwentyCards() {
        String id = sessions.createSession().sessionId();
        var host = sessions.joinSession(id, new JoinRequest(null, "방장", List.of(), null, null));
        var guest = sessions.joinSession(id, new JoinRequest(null, "친구", List.of(), null, null));
        sessions.startSession(id, new HostActionRequest(host.participantId(), host.actionToken()));
        for (int round = 1; round <= 4; round++) {
            allDislike(id, host, guest, round);
            if (round == 1) continue;
            var paused = sessions.getResult(id);
            assertEquals("ROUND_DECISION", paused.matchType());
            assertEquals(round < 4, paused.roundDecision().canContinue());
            if (round < 4) {
                var next = sessions.decideRound(id, new DecisionRequest(host.participantId(), host.actionToken(), round, "CONTINUE"));
                assertEquals(round + 1, next.currentRound());
                assertNull(next.matchType());
                assertFalse(next.searchApproved());
            }
        }
        assertEquals(0, sessions.getResult(id).roundDecision().nextCardCount());
        assertEquals(409, assertThrows(ResponseStatusException.class, () ->
                sessions.decideRound(id, new DecisionRequest(host.participantId(), host.actionToken(), 4, "CONTINUE")))
                .getStatusCode().value());
        assertEquals(409, assertThrows(ResponseStatusException.class, () ->
                sessions.retry(id, new HostActionRequest(host.participantId(), host.actionToken())))
                .getStatusCode().value());
    }

    @Test
    void unanimousGroupStillFinishesAfterFirstRound() {
        String id = sessions.createSession().sessionId();
        var host = sessions.joinSession(id, new JoinRequest(null, "방장", List.of(), null, null));
        var guest = sessions.joinSession(id, new JoinRequest(null, "친구", List.of(), null, null));
        sessions.startSession(id, new HostActionRequest(host.participantId(), host.actionToken()));
        List<SwipeItem> same = sessions.getCards(id, 1).cards().stream()
                .map(c -> new SwipeItem(c.id(), true)).toList();
        sessions.submitSwipes(id, new SwipeBatchRequest(host.participantId(), host.actionToken(), 1, same));
        sessions.submitSwipes(id, new SwipeBatchRequest(guest.participantId(), guest.actionToken(), 1, same));
        assertEquals("UNANIMOUS", sessions.getResult(id).matchType());
        assertEquals(1, sessions.getSessionStatus(id).currentRound());
        assertNull(sessions.getResult(id).roundDecision());
    }

    private void allDislike(String id, JoinResponse host, JoinResponse guest, int round) {
        List<SwipeItem> answers = sessions.getCards(id, round).cards().stream()
                .map(c -> new SwipeItem(c.id(), false)).toList();
        assertEquals(5, answers.size());
        sessions.submitSwipes(id, new SwipeBatchRequest(host.participantId(), host.actionToken(), round, answers));
        sessions.submitSwipes(id, new SwipeBatchRequest(guest.participantId(), guest.actionToken(), round, answers));
    }
}
