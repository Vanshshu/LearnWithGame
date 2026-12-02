package edu.rural.learning.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.Test;

import edu.rural.learning.config.AdaptiveScoreProperties;

class AdaptiveLearningServiceTest {

    private final AdaptiveLearningService service = new AdaptiveLearningService(new AdaptiveScoreProperties());

    @Test
    void selectsConfiguredActionsAtEveryScoreBandBoundary() {
        assertAction("49.99", "REINFORCEMENT", "EASIER");
        assertAction("50", "ADDITIONAL_PRACTICE", "PRACTICE");
        assertAction("69.99", "ADDITIONAL_PRACTICE", "PRACTICE");
        assertAction("70", "MAINTAIN_DIFFICULTY", "MAINTAIN");
        assertAction("89.99", "MAINTAIN_DIFFICULTY", "MAINTAIN");
        assertAction("90", "INCREASE_DIFFICULTY", "HARDER");
    }

    @Test
    void rationaleExplainsThePerformanceFactorsThatInfluencedTheRecommendation() {
        AdaptiveLearningService.AdaptiveDecision decision = service.evaluate(input("42.5", Map.of("Fractions", 2)));

        assertTrue(decision.rationale().contains("Accuracy was 50%"));
        assertTrue(decision.rationale().contains("recent average was 61%"));
        assertTrue(decision.rationale().contains("this was attempt 4"));
        assertTrue(decision.rationale().contains("topic mastery is 40%"));
        assertTrue(decision.rationale().contains("time spent was 125 seconds"));
        assertTrue(decision.rationale().contains("Fractions (2)"));
    }

    private void assertAction(String score, String expectedType, String expectedDifficultyAction) {
        AdaptiveLearningService.AdaptiveDecision decision = service.evaluate(input(score, Map.of()));
        assertEquals(expectedType, decision.recommendationType());
        assertEquals(expectedDifficultyAction, decision.difficultyAction());
    }

    private AdaptiveLearningService.AdaptiveInput input(String score, Map<String, Integer> incorrectCategories) {
        return new AdaptiveLearningService.AdaptiveInput(
                new BigDecimal(score), new BigDecimal("50"), new BigDecimal("61"),
                3, 4, new BigDecimal("40"), 125, incorrectCategories);
    }
}
