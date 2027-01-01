package com.madcamp;

import com.madcamp.dto.SessionDtos.*;
import com.madcamp.service.SessionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:picknic-flow;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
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
}
