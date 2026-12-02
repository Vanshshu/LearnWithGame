package edu.rural.learning.api;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import edu.rural.learning.config.AuthenticatedUser;
import edu.rural.learning.service.AdminConsoleService;
import edu.rural.learning.service.AdminConsoleService.AdminOverview;
import edu.rural.learning.service.AdminConsoleService.AnalyticsOverview;
import edu.rural.learning.service.AdminConsoleService.BadgeInput;
import edu.rural.learning.service.AdminConsoleService.BadgeView;
import edu.rural.learning.service.AdminConsoleService.ChallengeView;
import edu.rural.learning.service.AdminConsoleService.ContentInput;
import edu.rural.learning.service.AdminConsoleService.ContentView;
import edu.rural.learning.service.AdminConsoleService.LearnerView;
import edu.rural.learning.service.AdminConsoleService.ObjectiveInput;
import edu.rural.learning.service.AdminConsoleService.ObjectiveView;
import edu.rural.learning.service.AdminConsoleService.QuestionInput;
import edu.rural.learning.service.AdminConsoleService.QuestionView;
import edu.rural.learning.service.AdminConsoleService.QuizInput;
import edu.rural.learning.service.AdminConsoleService.QuizView;
import edu.rural.learning.service.AdminConsoleService.ReferenceDownload;
import edu.rural.learning.service.AdminConsoleService.ReferenceView;
import edu.rural.learning.service.AdminConsoleService.SubjectInput;
import edu.rural.learning.service.AdminConsoleService.SubjectView;
import edu.rural.learning.service.AdminConsoleService.TopicInput;
import edu.rural.learning.service.AdminConsoleService.TopicView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@Validated
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminConsoleController {

    private static final Pattern DIFFICULTY = Pattern.compile("BEGINNER|INTERMEDIATE|ADVANCED");
    private static final Pattern STATUS = Pattern.compile("DRAFT|PUBLISHED|ARCHIVED");
    private static final Pattern CONTENT_TYPE = Pattern.compile(
            "EXPLANATION|EXAMPLE|KEY_CONCEPTS|IMPORTANT_POINTS|SUMMARY|REVISION|PRACTICE");
    private static final Pattern QUESTION_TYPE = Pattern.compile(
            "MULTIPLE_CHOICE|TRUE_FALSE|SHORT_ANSWER");

    private final AdminConsoleService adminService;

    public AdminConsoleController(AdminConsoleService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/overview")
    public AdminOverview overview() {
        return adminService.getOverview();
    }

    @GetMapping("/subjects")
    public List<SubjectView> subjects() {
        return adminService.getSubjects();
    }

    @PostMapping("/subjects")
    public ResponseEntity<SubjectView> createSubject(@Valid @RequestBody SubjectRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                adminService.createSubject(new SubjectInput(request.name(), request.description())));
    }

    @PutMapping("/subjects/{id}")
    public SubjectView updateSubject(@PathVariable @Positive long id, @Valid @RequestBody SubjectRequest request) {
        return adminService.updateSubject(id, new SubjectInput(request.name(), request.description()));
    }

    @DeleteMapping("/subjects/{id}")
    public ResponseEntity<Void> deleteSubject(@PathVariable @Positive long id) {
        adminService.deleteSubject(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/topics")
    public List<TopicView> topics(@RequestParam(required = false) Long subjectId) {
        return adminService.getTopics(subjectId);
    }

    @PostMapping("/topics")
    public ResponseEntity<TopicView> createTopic(@Valid @RequestBody TopicRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createTopic(topicInput(request)));
    }

    @PutMapping("/topics/{id}")
    public TopicView updateTopic(
            @PathVariable @Positive long id, @Valid @RequestBody TopicRequest request) {
        return adminService.updateTopic(id, topicInput(request));
    }

    @DeleteMapping("/topics/{id}")
    public ResponseEntity<Void> deleteTopic(@PathVariable @Positive long id) {
        adminService.deleteTopic(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/objectives")
    public List<ObjectiveView> objectives(@RequestParam(required = false) Long topicId) {
        return adminService.getObjectives(topicId);
    }

    @PostMapping("/objectives")
    public ResponseEntity<ObjectiveView> createObjective(@Valid @RequestBody ObjectiveRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                adminService.createObjective(objectiveInput(request)));
    }

    @PutMapping("/objectives/{id}")
    public ObjectiveView updateObjective(
            @PathVariable @Positive long id, @Valid @RequestBody ObjectiveRequest request) {
        return adminService.updateObjective(id, objectiveInput(request));
    }

    @DeleteMapping("/objectives/{id}")
    public ResponseEntity<Void> deleteObjective(@PathVariable @Positive long id) {
        adminService.deleteObjective(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/content")
    public List<ContentView> content(@RequestParam(required = false) Long objectiveId) {
        return adminService.getContent(objectiveId);
    }

    @PostMapping("/content")
    public ResponseEntity<ContentView> createContent(@Valid @RequestBody ContentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                adminService.createContent(contentInput(request)));
    }

    @PutMapping("/content/{id}")
    public ContentView updateContent(
            @PathVariable @Positive long id, @Valid @RequestBody ContentRequest request) {
        return adminService.updateContent(id, contentInput(request));
    }

    @DeleteMapping("/content/{id}")
    public ResponseEntity<Void> deleteContent(@PathVariable @Positive long id) {
        adminService.deleteContent(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/content/{id}/references", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ReferenceView> uploadReference(
            @PathVariable @Positive long id,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal AuthenticatedUser principal) throws java.io.IOException {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.uploadReference(
                id, principal.getId(), file.getOriginalFilename(), file.getContentType(), file.getBytes()));
    }

    @GetMapping("/content/{id}/references/{referenceId}")
    public ResponseEntity<byte[]> downloadReference(
            @PathVariable @Positive long id, @PathVariable @Positive long referenceId) {
        ReferenceDownload file = adminService.downloadReference(id, referenceId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(file.contentType()));
        headers.setContentLength(file.data().length);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(file.fileName(), StandardCharsets.UTF_8).build());
        headers.set("X-Content-Type-Options", "nosniff");
        return ResponseEntity.ok().headers(headers).body(file.data());
    }

    @DeleteMapping("/content/{id}/references/{referenceId}")
    public ResponseEntity<Void> deleteReference(
            @PathVariable @Positive long id, @PathVariable @Positive long referenceId) {
        adminService.deleteReference(id, referenceId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/quizzes")
    public List<QuizView> quizzes(@RequestParam(required = false) Long topicId) {
        return adminService.getQuizzes(topicId);
    }

    @PostMapping("/quizzes")
    public ResponseEntity<QuizView> createQuiz(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody QuizRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                adminService.createQuiz(principal.getId(), quizInput(request)));
    }

    @PutMapping("/quizzes/{id}")
    public QuizView updateQuiz(@PathVariable @Positive long id, @Valid @RequestBody QuizRequest request) {
        return adminService.updateQuiz(id, quizInput(request));
    }

    @DeleteMapping("/quizzes/{id}")
    public ResponseEntity<Void> deleteQuiz(@PathVariable @Positive long id) {
        adminService.deleteQuiz(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/questions")
    public List<QuestionView> questions(@RequestParam(required = false) Long quizId) {
        return adminService.getQuestions(quizId);
    }

    @PostMapping("/questions")
    public ResponseEntity<QuestionView> createQuestion(@Valid @RequestBody QuestionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                adminService.createQuestion(questionInput(request)));
    }

    @PutMapping("/questions/{id}")
    public QuestionView updateQuestion(
            @PathVariable @Positive long id, @Valid @RequestBody QuestionRequest request) {
        return adminService.updateQuestion(id, questionInput(request));
    }

    @DeleteMapping("/questions/{id}")
    public ResponseEntity<Void> deleteQuestion(@PathVariable @Positive long id) {
        adminService.deleteQuestion(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/badges")
    public List<BadgeView> badges() {
        return adminService.getBadges();
    }

    @PostMapping("/badges")
    public ResponseEntity<BadgeView> createBadge(@Valid @RequestBody BadgeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createBadge(badgeInput(request)));
    }

    @PutMapping("/badges/{id}")
    public BadgeView updateBadge(@PathVariable @Positive long id, @Valid @RequestBody BadgeRequest request) {
        return adminService.updateBadge(id, badgeInput(request));
    }

    @DeleteMapping("/badges/{id}")
    public ResponseEntity<Void> deleteBadge(@PathVariable @Positive long id) {
        adminService.deleteBadge(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/learners")
    public List<LearnerView> learners() {
        return adminService.getLearners();
    }

    @GetMapping("/analytics")
    public AnalyticsOverview analytics() {
        return adminService.getAnalytics();
    }

    private TopicInput topicInput(TopicRequest request) {
        return new TopicInput(request.subjectId(), request.title(), request.description(), request.sortOrder(),
                request.difficulty(), request.prerequisiteTopicId(),
                request.estimatedLearningTimeMinutes(), request.status());
    }

    private ObjectiveInput objectiveInput(ObjectiveRequest request) {
        return new ObjectiveInput(request.topicId(), request.code(), request.description(), request.difficulty(),
                request.prerequisiteObjectiveId(), request.estimatedLearningTimeMinutes(), request.status(),
                request.masteryThreshold());
    }

    private ContentInput contentInput(ContentRequest request) {
        return new ContentInput(request.objectiveId(), request.title(), request.contentType(), request.body(),
                request.mediaUrl(), request.interactiveData(), request.sortOrder());
    }

    private QuizInput quizInput(QuizRequest request) {
        return new QuizInput(request.topicId(), request.title(), request.description(), request.passingScore(),
                request.timeLimitSeconds(), request.published());
    }

    private QuestionInput questionInput(QuestionRequest request) {
        return new QuestionInput(request.quizId(), request.prompt(), request.questionType(), request.options(),
                request.correctAnswers(), request.explanation(), request.category(), request.points(),
                request.sortOrder());
    }

    private BadgeInput badgeInput(BadgeRequest request) {
        return new BadgeInput(request.name(), request.description(), request.iconUrl(), request.xpReward(),
                request.coinReward(), request.criteria());
    }

    public record SubjectRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 4000) String description) { }

    public record TopicRequest(
            @Positive long subjectId,
            @NotBlank @Size(max = 180) String title,
            @Size(max = 4000) String description,
            @Min(0) int sortOrder,
            @NotBlank @jakarta.validation.constraints.Pattern(regexp = "BEGINNER|INTERMEDIATE|ADVANCED") String difficulty,
            @Positive Long prerequisiteTopicId,
            @Min(1) int estimatedLearningTimeMinutes,
            @NotBlank @jakarta.validation.constraints.Pattern(regexp = "DRAFT|PUBLISHED|ARCHIVED") String status) { }

    public record ObjectiveRequest(
            @Positive long topicId,
            @NotBlank @Size(max = 80) String code,
            @NotBlank @Size(max = 4000) String description,
            @NotBlank @jakarta.validation.constraints.Pattern(regexp = "BEGINNER|INTERMEDIATE|ADVANCED") String difficulty,
            @Positive Long prerequisiteObjectiveId,
            @Min(1) int estimatedLearningTimeMinutes,
            @NotBlank @jakarta.validation.constraints.Pattern(regexp = "DRAFT|PUBLISHED|ARCHIVED") String status,
            @NotNull @DecimalMin("0.0") @DecimalMax("100.0") java.math.BigDecimal masteryThreshold) { }

    public record ContentRequest(
            @Positive long objectiveId,
            @NotBlank @Size(max = 180) String title,
            @NotBlank @jakarta.validation.constraints.Pattern(regexp = "EXPLANATION|EXAMPLE|KEY_CONCEPTS|IMPORTANT_POINTS|SUMMARY|REVISION|PRACTICE")
            String contentType,
            @Size(max = 100000) String body,
            @Size(max = 2048) String mediaUrl,
            com.fasterxml.jackson.databind.JsonNode interactiveData,
            @Min(0) int sortOrder) { }

    public record QuizRequest(
            @Positive long topicId,
            @NotBlank @Size(max = 180) String title,
            @Size(max = 4000) String description,
            @NotNull @DecimalMin("0.0") @DecimalMax("100.0") java.math.BigDecimal passingScore,
            @Min(1) int timeLimitSeconds,
            boolean published) { }

    public record QuestionRequest(
            @Positive long quizId,
            @NotBlank @Size(max = 4000) String prompt,
            @NotBlank @jakarta.validation.constraints.Pattern(regexp = "MULTIPLE_CHOICE|TRUE_FALSE|SHORT_ANSWER") String questionType,
            @Size(max = 5) List<@NotBlank @Size(max = 500) String> options,
            @NotEmpty List<@NotBlank @Size(max = 500) String> correctAnswers,
            @Size(max = 4000) String explanation,
            @NotBlank @Size(max = 100) String category,
            @NotNull @DecimalMin(value = "0", inclusive = false) java.math.BigDecimal points,
            @Min(0) int sortOrder) { }

    public record BadgeRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 4000) String description,
            @Size(max = 2048) String iconUrl,
            @Min(0) int xpReward,
            @Min(0) int coinReward,
            com.fasterxml.jackson.databind.JsonNode criteria) { }
}
