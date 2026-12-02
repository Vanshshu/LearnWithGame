package edu.rural.learning.ai;

import java.net.http.HttpClient;
import java.net.URI;
import java.util.List;
import java.util.Map;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.databind.JsonNode;

import edu.rural.learning.config.AiProviderProperties;

@Component
public class OpenAiCompatibleAiProvider implements AiProvider {

    private final AiProviderProperties properties;
    private final RestClient restClient;

    public OpenAiCompatibleAiProvider(AiProviderProperties properties) {
        this.properties = properties;
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.getConnectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.getReadTimeout());
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    @Override
    public String generateJson(AiProviderRequest request) {
        if (properties.getEndpoint() == null || properties.getEndpoint().isBlank()
                || properties.getApiKey() == null || properties.getApiKey().isBlank()
                || properties.getModel() == null || properties.getModel().isBlank()) {
            throw new AiProviderException("The AI provider is not configured");
        }
        URI endpoint;
        try {
            endpoint = URI.create(properties.getEndpoint());
        } catch (IllegalArgumentException exception) {
            throw new AiProviderException("The configured AI endpoint is invalid", exception);
        }
        boolean localHttp = "http".equalsIgnoreCase(endpoint.getScheme())
                && endpoint.getHost() != null
                && List.of("localhost", "127.0.0.1", "::1").contains(endpoint.getHost().toLowerCase());
        if (!"https".equalsIgnoreCase(endpoint.getScheme()) && !localHttp) {
            throw new AiProviderException("The configured AI endpoint must use HTTPS");
        }
        if (endpoint.getUserInfo() != null) {
            throw new AiProviderException("The configured AI endpoint must not contain embedded credentials");
        }
        try {
            JsonNode response = restClient.post()
                    .uri(endpoint)
                    .header("Authorization", "Bearer " + properties.getApiKey())
                    .body(Map.of(
                            "model", properties.getModel(),
                            "messages", List.of(
                                    Map.of("role", "system", "content", request.systemPrompt()),
                                    Map.of("role", "user", "content", request.userPrompt())),
                            "response_format", Map.of("type", "json_object")))
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode content = response == null ? null
                    : response.path("choices").path(0).path("message").path("content");
            if (content == null || !content.isTextual() || content.asText().isBlank()) {
                throw new AiProviderException("The AI provider returned no structured content");
            }
            return content.asText();
        } catch (RestClientException exception) {
            throw new AiProviderException("The AI provider could not complete the request", exception);
        }
    }

    @Override
    public String modelName() {
        return properties.getModel();
    }
}
