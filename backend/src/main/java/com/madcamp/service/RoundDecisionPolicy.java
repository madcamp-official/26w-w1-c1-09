package com.madcamp.service;

/** 그룹의 불필요한 카드 반복을 제한하고 명확한 합의가 없을 때 방장에게 선택권을 준다. */
final class RoundDecisionPolicy {
    static final int FIRST_DECISION_ROUND = 2;
    static final int MAX_GROUP_ROUNDS = 4;
    static final String MATCH_TYPE = "ROUND_DECISION";

    private RoundDecisionPolicy() {
    }

    static boolean checkpoint(int finishedRound) {
        return finishedRound >= FIRST_DECISION_ROUND;
    }

    static boolean canContinue(int currentRound, int availableMenus) {
        return currentRound < MAX_GROUP_ROUNDS && availableMenus > 0;
    }

    static boolean automaticFinish(boolean specialistFull, boolean unanimous) {
        return specialistFull || unanimous;
    }
}
