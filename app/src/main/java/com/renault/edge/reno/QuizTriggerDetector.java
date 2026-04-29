package com.renault.edge.reno;

import java.util.regex.Pattern;

final class QuizTriggerDetector {

    private static final Pattern QUIZ_TRIGGER_PATTERN =
            Pattern.compile("(?i)\\b(?:bored|quiz|ignite)\\b");

    private QuizTriggerDetector() {
    }

    static boolean shouldOfferQuiz(String userSentence) {
        return userSentence != null && QUIZ_TRIGGER_PATTERN.matcher(userSentence).find();
    }
}
