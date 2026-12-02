package edu.rural.learning.ai;

import java.util.List;

public final class AiContentModels {

    private AiContentModels() {
    }

    public record LearningScope(
            long subjectId, String subjectName, long topicId, String topicTitle,
            String difficulty, long objectiveId, String objectiveCode, String objectiveDescription) {
    }

    public record Generation<T>(
            T content, boolean available, String model, String fallbackMessage) {
    }

    public record GeneratedLesson(String title, List<LessonSection> sections) {
    }

    public record LessonSection(String contentType, String title, String body) {
    }

    public record GeneratedQuiz(String title, String description, List<GeneratedQuestion> questions) {
    }

    public record GeneratedQuestion(
            String questionType, String category, String prompt, List<String> options,
            List<String> correctAnswers, String explanation, double points) {
    }

    public record TextContent(String text) {
    }

    public record ExamplesContent(List<String> examples) {
    }

    public record RevisionContent(String summary, List<String> revisionPoints) {
    }

    public record RecommendationContent(String recommendation, String rationale) {
    }
}
