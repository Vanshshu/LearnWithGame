package edu.rural.learning;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import edu.rural.learning.config.AdaptiveScoreProperties;
import edu.rural.learning.config.AiProviderProperties;

@SpringBootApplication
@EnableConfigurationProperties({ AdaptiveScoreProperties.class, AiProviderProperties.class })
public class GamifiedLearningApplication {

    public static void main(String[] args) {
        SpringApplication.run(GamifiedLearningApplication.class, args);
    }
}
