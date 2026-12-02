package edu.rural.learning.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import edu.rural.learning.config.AdaptiveScoreProperties.ScoreBand;

class AdaptiveScorePropertiesTest {

    private final AdaptiveScoreProperties properties = new AdaptiveScoreProperties();

    @Test
    void classifiesDefaultBandBoundaries() {
        assertEquals(ScoreBand.BELOW_EXPECTATIONS, properties.classify(49));
        assertEquals(ScoreBand.DEVELOPING, properties.classify(50));
        assertEquals(ScoreBand.DEVELOPING, properties.classify(69));
        assertEquals(ScoreBand.PROFICIENT, properties.classify(70));
        assertEquals(ScoreBand.PROFICIENT, properties.classify(89));
        assertEquals(ScoreBand.ADVANCED, properties.classify(90));
        assertEquals(ScoreBand.ADVANCED, properties.classify(100));
    }

    @Test
    void rejectsScoresOutsidePercentageRange() {
        assertThrows(IllegalArgumentException.class, () -> properties.classify(-1));
        assertThrows(IllegalArgumentException.class, () -> properties.classify(101));
    }
}
