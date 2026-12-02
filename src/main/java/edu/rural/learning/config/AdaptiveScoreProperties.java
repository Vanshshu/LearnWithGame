package edu.rural.learning.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@Validated
@ConfigurationProperties(prefix = "app.adaptive-score.thresholds")
public class AdaptiveScoreProperties {

    @Min(0)
    @Max(98)
    private int lowMax = 49;

    @Min(1)
    @Max(99)
    private int mediumMax = 69;

    @Min(2)
    @Max(100)
    private int highMax = 89;

    @AssertTrue(message = "Score band thresholds must be strictly increasing and less than 100")
    public boolean isThresholdOrderValid() {
        return lowMax < mediumMax && mediumMax < highMax && highMax < 100;
    }

    public ScoreBand classify(int score) {
        if (score < 0 || score > 100) {
            throw new IllegalArgumentException("Score must be between 0 and 100");
        }
        if (score <= lowMax) {
            return ScoreBand.BELOW_EXPECTATIONS;
        }
        if (score <= mediumMax) {
            return ScoreBand.DEVELOPING;
        }
        if (score <= highMax) {
            return ScoreBand.PROFICIENT;
        }
        return ScoreBand.ADVANCED;
    }

    public int getLowMax() {
        return lowMax;
    }

    public void setLowMax(int lowMax) {
        this.lowMax = lowMax;
    }

    public int getMediumMax() {
        return mediumMax;
    }

    public void setMediumMax(int mediumMax) {
        this.mediumMax = mediumMax;
    }

    public int getHighMax() {
        return highMax;
    }

    public void setHighMax(int highMax) {
        this.highMax = highMax;
    }

    public enum ScoreBand {
        BELOW_EXPECTATIONS,
        DEVELOPING,
        PROFICIENT,
        ADVANCED
    }
}
