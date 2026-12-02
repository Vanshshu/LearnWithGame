package edu.rural.learning.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.StringJoiner;

import org.springframework.stereotype.Service;

import edu.rural.learning.config.AdaptiveScoreProperties;
import edu.rural.learning.config.AdaptiveScoreProperties.ScoreBand;

@Service
public class AdaptiveLearningService {

    private final AdaptiveScoreProperties scoreProperties;

    public AdaptiveLearningService(AdaptiveScoreProperties scoreProperties) {
        this.scoreProperties = scoreProperties;
    }

    public AdaptiveDecision evaluate(AdaptiveInput input) {
        validate(input.scorePercent(), "score");
        validate(input.accuracyPercent(), "accuracy");
        validate(input.recentAverageScore(), "recent average");
        validate(input.topicMasteryPercent(), "topic mastery");

        int wholeScore = input.scorePercent().setScale(0, RoundingMode.FLOOR).intValueExact();
        ScoreBand band = scoreProperties.classify(wholeScore);
        String recommendationType;
        String difficultyAction;
        String scoreReason;
        switch (band) {
            case BELOW_EXPECTATIONS -> {
                recommendationType = "REINFORCEMENT";
                difficultyAction = "EASIER";
                scoreReason = "below 50%, so reinforcement and easier content are recommended";
            }
            case DEVELOPING -> {
                recommendationType = "ADDITIONAL_PRACTICE";
                difficultyAction = "PRACTICE";
                scoreReason = "between 50% and 69%, so additional practice is recommended";
            }
            case PROFICIENT -> {
                recommendationType = "MAINTAIN_DIFFICULTY";
                difficultyAction = "MAINTAIN";
                scoreReason = "between 70% and 89%, so the current difficulty should be maintained";
            }
            case ADVANCED -> {
                recommendationType = "INCREASE_DIFFICULTY";
                difficultyAction = "HARDER";
                scoreReason = "at least 90%, so a higher-difficulty lesson is recommended";
            }
            default -> throw new IllegalStateException("Unsupported adaptive score band: " + band);
        }

        StringJoiner missedCategories = new StringJoiner(", ");
        input.incorrectQuestionCategories().entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(3)
                .forEach(entry -> missedCategories.add(entry.getKey() + " (" + entry.getValue() + ")"));

        String reason = "Your quiz score was " + format(input.scorePercent()) + "%, " + scoreReason + ". "
                + "Accuracy was " + format(input.accuracyPercent()) + "%; your recent average was "
                + format(input.recentAverageScore()) + "% across " + input.recentAttemptCount()
                + " recent attempts; this was attempt " + input.attemptCount()
                + "; topic mastery is " + format(input.topicMasteryPercent()) + "%; "
                + "time spent was " + input.timeSpentSeconds() + " seconds. "
                + (missedCategories.length() == 0
                        ? "No incorrect question categories were recorded."
                        : "Most missed categories: " + missedCategories + ".");
        return new AdaptiveDecision(recommendationType, difficultyAction, reason);
    }

    private static void validate(BigDecimal value, String field) {
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0
                || value.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException(field + " must be between 0 and 100");
        }
    }

    private static String format(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    public record AdaptiveInput(
            BigDecimal scorePercent,
            BigDecimal accuracyPercent,
            BigDecimal recentAverageScore,
            int recentAttemptCount,
            int attemptCount,
            BigDecimal topicMasteryPercent,
            long timeSpentSeconds,
            Map<String, Integer> incorrectQuestionCategories) {

        public AdaptiveInput {
            incorrectQuestionCategories = incorrectQuestionCategories == null
                    ? Map.of() : Map.copyOf(incorrectQuestionCategories);
            if (recentAttemptCount < 0 || attemptCount < 1 || timeSpentSeconds < 0) {
                throw new IllegalArgumentException("Attempt counts and time must be non-negative");
            }
        }
    }

    public record AdaptiveDecision(String recommendationType, String difficultyAction, String rationale) {
    }
}
