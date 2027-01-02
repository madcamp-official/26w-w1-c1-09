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
        assertEquals(3, afterSecond.currentRound());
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
}
