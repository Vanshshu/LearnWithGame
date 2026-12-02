package edu.rural.learning.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

class AiFrontendSecretTest {

    @Test
    void frontendSourcesContainNoProviderSecretConfiguration() throws IOException {
        Path frontendSource = Path.of("frontend", "src");
        List<String> forbiddenNames = List.of(
                "AI_API_KEY", "OPENAI_API_KEY", "ANTHROPIC_API_KEY", "GOOGLE_AI_API_KEY", "VITE_AI");
        try (Stream<Path> paths = Files.walk(frontendSource)) {
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                String source = Files.readString(path, StandardCharsets.UTF_8);
                for (String secretName : forbiddenNames) {
                    assertFalse(source.contains(secretName), "Provider secret configuration in " + path);
                }
                assertFalse(source.matches("(?is).*Bearer\\s+sk-[A-Za-z0-9_-]{16,}.*"),
                        "A provider credential must not be embedded in " + path);
            }
        }
    }
}
