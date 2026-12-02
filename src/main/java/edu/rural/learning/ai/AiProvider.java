package edu.rural.learning.ai;

public interface AiProvider {

    String generateJson(AiProviderRequest request);

    String modelName();

    record AiProviderRequest(String systemPrompt, String userPrompt) {
    }
}
