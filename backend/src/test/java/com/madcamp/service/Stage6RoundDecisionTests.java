package com.madcamp.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class Stage6RoundDecisionTests {
    @Test
    void automaticFirstRoundAndHostCheckpointAfterTenCards() {
        assertFalse(RoundDecisionPolicy.checkpoint(1));
        assertTrue(RoundDecisionPolicy.checkpoint(2));
        assertTrue(RoundDecisionPolicy.checkpoint(3));
        assertTrue(RoundDecisionPolicy.checkpoint(4));
    }

    @Test
    void hardRoundCapAndEmptyCatalogStopExtensions() {
        assertTrue(RoundDecisionPolicy.canContinue(2, 5));
        assertTrue(RoundDecisionPolicy.canContinue(3, 1));
        assertFalse(RoundDecisionPolicy.canContinue(4, 100));
        assertFalse(RoundDecisionPolicy.canContinue(2, 0));
    }

    @Test
    void completeSpecialistOrUnanimousMenuStillFinishesAutomatically() {
        assertTrue(RoundDecisionPolicy.automaticFinish(true, false));
        assertTrue(RoundDecisionPolicy.automaticFinish(false, true));
        assertTrue(RoundDecisionPolicy.automaticFinish(true, true));
        assertFalse(RoundDecisionPolicy.automaticFinish(false, false));
    }
}
