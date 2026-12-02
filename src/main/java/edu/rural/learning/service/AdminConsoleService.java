package edu.rural.learning.service;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
@Transactional(readOnly = true)
public class AdminConsoleService {

    private static final Set<String> DIFFICULTIES = Set.of("BEGINNER", "INTERMEDIATE", "ADVANCED");
    private static final Set<String> STATUSES = Set.of("DRAFT", "PUBLISHED", "ARCHIVED");
    private static final Set<String> QUESTION_TYPES = Set.of("MULTIPLE_CHOICE", "TRUE_FALSE", "SHORT_ANSWER");
    private static final Set<String> CONTENT_TYPES = Set.of(
            "EXPLANATION", "EXAMPLE", "KEY_CONCEPTS", "IMPORTANT_POINTS", "SUMMARY", "REVISION", "PRACTICE");
    private static final Set<String> CHALLENGE_TYPES = Set.of(
            "LESSONS_COMPLETED", "QUIZZES_COMPLETED", "PERFECT_QUIZZES", "DAILY_LOGINS");
    private static final Set<String> CHALLENGE_PERIODS = Set.of("DAILY", "WEEKLY", "MONTHLY", "ONE_TIME");
    private static final Set<String> REFERENCE_TYPES = Set.of(
            "application/pdf", "text/plain", "text/markdown", "image/png", "image/jpeg", "image/webp");
    private static final int MAX_REFERENCE_BYTES = 5 * 1024 * 1024;

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    public AdminConsoleService(
            JdbcTemplate jdbc, ObjectMapper objectMapper, NotificationService notificationService) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.notificationService = notificationService;
    }

    public AdminOverview getOverview() {
        return new AdminOverview(
                count("SELECT COUNT(*) FROM users WHERE role = 'STUDENT'"),
                count("SELECT COUNT(*) FROM subjects"),
                count("SELECT COUNT(*) FROM topics"),
                count("SELECT COUNT(*) FROM learning_objectives"),
                count("SELECT COUNT(*) FROM quizzes"),
                count("SELECT COUNT(*) FROM ai_content_reviews WHERE status = 'PENDING'"),
                count("SELECT COUNT(*) FROM challenges WHERE status = 'ACTIVE' AND ends_at > CURRENT_TIMESTAMP"),
                count("SELECT COUNT(DISTINCT user_id) FROM streaks WHERE last_activity_date >= ?",
                        LocalDate.now(ZoneOffset.UTC).minusDays(7)),
                jdbc.queryForObject("SELECT 1", Integer.class) == 1 ? "ONLINE" : "UNAVAILABLE");
    }

    public List<SubjectView> getSubjects() {
        return jdbc.query("""
                SELECT id, name, description FROM subjects ORDER BY name, id
                """, (rs, row) -> new SubjectView(rs.getLong("id"), rs.getString("name"),
                rs.getString("description")));
    }

    @Transactional
    public SubjectView createSubject(SubjectInput input) {
        long id = insertId("INSERT INTO subjects (name, description) VALUES (?, ?)",
                input.name().trim(), input.description());
        return getSubject(id);
    }

    @Transactional
    public SubjectView updateSubject(long id, SubjectInput input) {
        requireExists("SELECT COUNT(*) FROM subjects WHERE id = ?", id, "Subject");
        jdbc.update("UPDATE subjects SET name = ?, description = ? WHERE id = ?",
                input.name().trim(), input.description(), id);
        return getSubject(id);
    }

    @Transactional
    public void deleteSubject(long id) {
        requireExists("SELECT COUNT(*) FROM subjects WHERE id = ?", id, "Subject");
        requireNoDependents("SELECT COUNT(*) FROM topics WHERE subject_id = ?", id,
                "Delete or move its topics before deleting this subject");
        jdbc.update("DELETE FROM subjects WHERE id = ?", id);
    }

    public List<TopicView> getTopics(Long subjectId) {
        return jdbc.query("""
                SELECT t.id, t.subject_id, s.name AS subject_name, t.title, t.description, t.sort_order,
                       t.difficulty, t.prerequisite_topic_id, parent.title AS prerequisite_title,
                       t.estimated_learning_time_minutes, t.status
                FROM topics t JOIN subjects s ON s.id = t.subject_id
                LEFT JOIN topics parent ON parent.id = t.prerequisite_topic_id
                WHERE (? IS NULL OR t.subject_id = ?)
                ORDER BY s.name, t.sort_order, t.id
                """, (rs, row) -> new TopicView(rs.getLong("id"), rs.getLong("subject_id"),
                rs.getString("subject_name"), rs.getString("title"), rs.getString("description"),
                rs.getInt("sort_order"), rs.getString("difficulty"),
                nullableLong(rs, "prerequisite_topic_id"), rs.getString("prerequisite_title"),
                rs.getInt("estimated_learning_time_minutes"), rs.getString("status")),
                subjectId, subjectId);
    }

    @Transactional
    public TopicView createTopic(TopicInput input) {
        validateTopicInput(input, null);
        long id = insertId("""
                INSERT INTO topics
                    (subject_id, title, description, sort_order, difficulty, prerequisite_topic_id,
                     estimated_learning_time_minutes, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, input.subjectId(), input.title().trim(), input.description(), input.sortOrder(),
                input.difficulty(), input.prerequisiteTopicId(), input.estimatedLearningTimeMinutes(), input.status());
        return getTopic(id);
    }

    @Transactional
    public TopicView updateTopic(long id, TopicInput input) {
        requireExists("SELECT COUNT(*) FROM topics WHERE id = ?", id, "Topic");
        validateTopicInput(input, id);
        jdbc.update("""
                UPDATE topics SET subject_id = ?, title = ?, description = ?, sort_order = ?, difficulty = ?,
                    prerequisite_topic_id = ?, estimated_learning_time_minutes = ?, status = ?
                WHERE id = ?
                """, input.subjectId(), input.title().trim(), input.description(), input.sortOrder(),
                input.difficulty(), input.prerequisiteTopicId(), input.estimatedLearningTimeMinutes(),
                input.status(), id);
        return getTopic(id);
    }

    @Transactional
    public void deleteTopic(long id) {
        requireExists("SELECT COUNT(*) FROM topics WHERE id = ?", id, "Topic");
        requireNoDependents("SELECT COUNT(*) FROM learning_objectives WHERE topic_id = ?", id,
                "Delete or move its learning objectives before deleting this topic");
        requireNoDependents("SELECT COUNT(*) FROM quizzes WHERE topic_id = ?", id,
                "Delete its quizzes before deleting this topic");
        jdbc.update("DELETE FROM topics WHERE id = ?", id);
    }

    public List<ObjectiveView> getObjectives(Long topicId) {
        return jdbc.query("""
                SELECT o.id, o.topic_id, t.title AS topic_title, o.code, o.description, o.difficulty,
                       o.prerequisite_objective_id, parent.code AS prerequisite_code,
                       o.estimated_learning_time_minutes, o.status, o.mastery_threshold
                FROM learning_objectives o JOIN topics t ON t.id = o.topic_id
                LEFT JOIN learning_objectives parent ON parent.id = o.prerequisite_objective_id
                WHERE (? IS NULL OR o.topic_id = ?)
                ORDER BY t.title, o.code
                """, (rs, row) -> new ObjectiveView(rs.getLong("id"), rs.getLong("topic_id"),
                rs.getString("topic_title"), rs.getString("code"), rs.getString("description"),
                rs.getString("difficulty"), nullableLong(rs, "prerequisite_objective_id"),
                rs.getString("prerequisite_code"), rs.getInt("estimated_learning_time_minutes"),
                rs.getString("status"), rs.getBigDecimal("mastery_threshold")), topicId, topicId);
    }

    @Transactional
    public ObjectiveView createObjective(ObjectiveInput input) {
        validateObjectiveInput(input, null);
        long id = insertId("""
                INSERT INTO learning_objectives
                    (topic_id, code, description, difficulty, prerequisite_objective_id,
                     estimated_learning_time_minutes, status, mastery_threshold)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, input.topicId(), input.code().trim(), input.description().trim(), input.difficulty(),
                input.prerequisiteObjectiveId(), input.estimatedLearningTimeMinutes(), input.status(),
                input.masteryThreshold());
        jdbc.update("""
                INSERT INTO progress (user_id, learning_objective_id, mastery_score, status)
                SELECT users.id, ?, 0, 'NOT_STARTED'
                FROM users
                WHERE users.role = 'STUDENT'
                  AND NOT EXISTS (
                      SELECT 1 FROM progress WHERE progress.user_id = users.id
                          AND progress.learning_objective_id = ?
                  )
                """, id, id);
        return getObjective(id);
    }

    @Transactional
    public ObjectiveView updateObjective(long id, ObjectiveInput input) {
        requireExists("SELECT COUNT(*) FROM learning_objectives WHERE id = ?", id, "Learning objective");
        validateObjectiveInput(input, id);
        jdbc.update("""
                UPDATE learning_objectives SET topic_id = ?, code = ?, description = ?, difficulty = ?,
                    prerequisite_objective_id = ?, estimated_learning_time_minutes = ?, status = ?,
                    mastery_threshold = ?
                WHERE id = ?
                """, input.topicId(), input.code().trim(), input.description().trim(), input.difficulty(),
                input.prerequisiteObjectiveId(), input.estimatedLearningTimeMinutes(), input.status(),
                input.masteryThreshold(), id);
        return getObjective(id);
    }

    @Transactional
    public void deleteObjective(long id) {
        requireExists("SELECT COUNT(*) FROM learning_objectives WHERE id = ?", id, "Learning objective");
        requireNoDependents("SELECT COUNT(*) FROM progress WHERE learning_objective_id = ?", id,
                "Learning history exists for this objective");
        requireNoDependents("SELECT COUNT(*) FROM learning_contents WHERE learning_objective_id = ?", id,
                "Delete its learning content before deleting this objective");
        requireNoDependents("SELECT COUNT(*) FROM ai_content_reviews WHERE objective_id = ?", id,
                "AI review history exists for this objective");
        jdbc.update("DELETE FROM learning_objectives WHERE id = ?", id);
    }

    public List<ContentView> getContent(Long objectiveId) {
        return jdbc.query("""
                SELECT c.id, c.learning_objective_id, o.code AS objective_code, c.title, c.content_type,
                       c.body, c.media_url, c.interactive_data_json, c.sort_order, c.ai_review_id,
                       r.status AS ai_review_status
                FROM learning_contents c
                JOIN learning_objectives o ON o.id = c.learning_objective_id
                LEFT JOIN ai_content_reviews r ON r.id = c.ai_review_id
                WHERE (? IS NULL OR c.learning_objective_id = ?)
                ORDER BY c.learning_objective_id, c.sort_order, c.id
                """, (rs, row) -> new ContentView(rs.getLong("id"),
                rs.getLong("learning_objective_id"), rs.getString("objective_code"),
                rs.getString("title"), rs.getString("content_type"), rs.getString("body"),
                rs.getString("media_url"), parseJson(rs.getString("interactive_data_json")),
                rs.getInt("sort_order"), nullableLong(rs, "ai_review_id"),
                rs.getString("ai_review_status"), listReferences(rs.getLong("id"))),
                objectiveId, objectiveId);
    }

    @Transactional
    public ContentView createContent(ContentInput input) {
        validateContentInput(input);
        requireExists("SELECT COUNT(*) FROM learning_objectives WHERE id = ?", input.objectiveId(),
                "Learning objective");
        long id = insertId("""
                INSERT INTO learning_contents
                    (learning_objective_id, title, content_type, body, media_url,
                     interactive_data_json, sort_order)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, input.objectiveId(), input.title().trim(), input.contentType(), input.body(),
                safeMediaUrl(input.mediaUrl()), serialize(input.interactiveData()), input.sortOrder());
        return getContentById(id);
    }

    @Transactional
    public ContentView updateContent(long id, ContentInput input) {
        requireExists("SELECT COUNT(*) FROM learning_contents WHERE id = ?", id, "Learning content");
        validateContentInput(input);
        requireExists("SELECT COUNT(*) FROM learning_objectives WHERE id = ?", input.objectiveId(),
                "Learning objective");
        String reviewStatus = jdbc.queryForObject("""
                SELECT r.status FROM learning_contents c LEFT JOIN ai_content_reviews r ON r.id = c.ai_review_id
                WHERE c.id = ?
                """, String.class, id);
        if ("PENDING".equals(reviewStatus) || "REJECTED".equals(reviewStatus)) {
            throw conflict("AI-generated content must be approved before editing or publishing");
        }
        jdbc.update("""
                UPDATE learning_contents SET learning_objective_id = ?, title = ?, content_type = ?,
                    body = ?, media_url = ?, interactive_data_json = ?, sort_order = ?
                WHERE id = ?
                """, input.objectiveId(), input.title().trim(), input.contentType(), input.body(),
                safeMediaUrl(input.mediaUrl()), serialize(input.interactiveData()), input.sortOrder(), id);
        return getContentById(id);
    }

    @Transactional
    public void deleteContent(long id) {
        requireExists("SELECT COUNT(*) FROM learning_contents WHERE id = ?", id, "Learning content");
        String reviewStatus = jdbc.queryForObject("""
                SELECT r.status FROM learning_contents c LEFT JOIN ai_content_reviews r ON r.id = c.ai_review_id
                WHERE c.id = ?
                """, String.class, id);
        if ("PENDING".equals(reviewStatus)) {
            throw conflict("Pending AI content must be reviewed from the AI content page");
        }
        jdbc.update("DELETE FROM learning_contents WHERE id = ?", id);
    }

    @Transactional
    public ReferenceView uploadReference(long contentId, long adminId, String fileName, String contentType,
            byte[] data) {
        requireExists("SELECT COUNT(*) FROM learning_contents WHERE id = ?", contentId, "Learning content");
        if (fileName == null || fileName.isBlank() || fileName.length() > 255
                || contentType == null || !REFERENCE_TYPES.contains(contentType.toLowerCase())
                || data == null || data.length == 0 || data.length > MAX_REFERENCE_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Attach a non-empty PDF, text, Markdown, PNG, JPEG, or WebP file up to 5 MB");
        }
        long id = insertReference(contentId, adminId, fileName, contentType.toLowerCase(), data);
        return getReferenceView(contentId, id);
    }

    public ReferenceDownload downloadReference(long contentId, long referenceId) {
        return jdbc.query("""
                SELECT id, file_name, content_type, file_data
                FROM learning_content_references WHERE id = ? AND learning_content_id = ?
                """, (rs, row) -> new ReferenceDownload(rs.getLong("id"), rs.getString("file_name"),
                rs.getString("content_type"), rs.getBytes("file_data")), referenceId, contentId)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reference file not found"));
    }

    @Transactional
    public void deleteReference(long contentId, long referenceId) {
        int deleted = jdbc.update("""
                DELETE FROM learning_content_references WHERE id = ? AND learning_content_id = ?
                """, referenceId, contentId);
        if (deleted == 0) {
            throw notFound("Reference file");
        }
    }

    public List<QuizView> getQuizzes(Long topicId) {
        return jdbc.query("""
                SELECT q.id, q.topic_id, t.title AS topic_title, q.title, q.description,
                       q.passing_score, q.time_limit_seconds, q.is_published, q.ai_review_id,
                       r.status AS ai_review_status,
                       (SELECT COUNT(*) FROM questions question WHERE question.quiz_id = q.id) AS question_count
                FROM quizzes q JOIN topics t ON t.id = q.topic_id
                LEFT JOIN ai_content_reviews r ON r.id = q.ai_review_id
                WHERE (? IS NULL OR q.topic_id = ?)
                ORDER BY t.title, q.title, q.id
                """, (rs, row) -> new QuizView(rs.getLong("id"), rs.getLong("topic_id"),
                rs.getString("topic_title"), rs.getString("title"), rs.getString("description"),
                rs.getBigDecimal("passing_score"), rs.getInt("time_limit_seconds"),
                rs.getBoolean("is_published"), rs.getInt("question_count"),
                nullableLong(rs, "ai_review_id"), rs.getString("ai_review_status")),
                topicId, topicId);
    }

    @Transactional
    public QuizView createQuiz(long adminId, QuizInput input) {
        validateQuizInput(input);
        requireExists("SELECT COUNT(*) FROM topics WHERE id = ?", input.topicId(), "Topic");
        long id = insertId("""
                INSERT INTO quizzes
                    (topic_id, created_by, title, description, passing_score, time_limit_seconds, is_published)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, input.topicId(), adminId, input.title().trim(), input.description(),
                input.passingScore(), input.timeLimitSeconds(), input.published());
        return getQuiz(id);
    }

    @Transactional
    public QuizView updateQuiz(long id, QuizInput input) {
        requireExists("SELECT COUNT(*) FROM quizzes WHERE id = ?", id, "Quiz");
        validateQuizInput(input);
        requireExists("SELECT COUNT(*) FROM topics WHERE id = ?", input.topicId(), "Topic");
        String aiStatus = jdbc.queryForObject("""
                SELECT r.status FROM quizzes q LEFT JOIN ai_content_reviews r ON r.id = q.ai_review_id
                WHERE q.id = ?
                """, String.class, id);
        if (aiStatus != null && !"APPROVED".equals(aiStatus)) {
            throw conflict("AI-generated quizzes must be approved in AI content review before editing or publishing");
        }
        jdbc.update("""
                UPDATE quizzes SET topic_id = ?, title = ?, description = ?, passing_score = ?,
                    time_limit_seconds = ?, is_published = ?
                WHERE id = ?
                """, input.topicId(), input.title().trim(), input.description(),
                input.passingScore(), input.timeLimitSeconds(), input.published(), id);
        return getQuiz(id);
    }

    @Transactional
    public void deleteQuiz(long id) {
        requireExists("SELECT COUNT(*) FROM quizzes WHERE id = ?", id, "Quiz");
        requireNoDependents("SELECT COUNT(*) FROM quiz_attempts WHERE quiz_id = ?", id,
                "Quiz attempts exist; this quiz cannot be deleted");
        String aiStatus = jdbc.queryForObject("""
                SELECT r.status FROM quizzes q LEFT JOIN ai_content_reviews r ON r.id = q.ai_review_id
                WHERE q.id = ?
                """, String.class, id);
        if ("PENDING".equals(aiStatus)) {
            throw conflict("Pending AI quizzes must be reviewed from the AI content page");
        }
        jdbc.update("DELETE FROM quizzes WHERE id = ?", id);
    }

    public List<QuestionView> getQuestions(Long quizId) {
        return jdbc.query("""
                SELECT q.id, q.quiz_id, quiz.title AS quiz_title, q.prompt, q.question_type,
                       q.options_json, q.correct_answer_json, q.explanation, q.category, q.points, q.sort_order
                FROM questions q JOIN quizzes quiz ON quiz.id = q.quiz_id
                WHERE (? IS NULL OR q.quiz_id = ?)
                ORDER BY q.quiz_id, q.sort_order, q.id
                """, (rs, row) -> new QuestionView(rs.getLong("id"), rs.getLong("quiz_id"),
                rs.getString("quiz_title"), rs.getString("prompt"), rs.getString("question_type"),
                parseJson(rs.getString("options_json")), parseJson(rs.getString("correct_answer_json")),
                rs.getString("explanation"), rs.getString("category"), rs.getBigDecimal("points"),
                rs.getInt("sort_order")), quizId, quizId);
    }

    @Transactional
    public QuestionView createQuestion(QuestionInput input) {
        validateQuestionInput(input);
        requireExists("SELECT COUNT(*) FROM quizzes WHERE id = ?", input.quizId(), "Quiz");
        requireNoPendingAiReview(input.quizId());
        long id = insertId("""
                INSERT INTO questions
                    (quiz_id, prompt, question_type, options_json, correct_answer_json, explanation,
                     category, points, sort_order)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, input.quizId(), input.prompt().trim(), input.questionType(),
                serialize(input.options()), serialize(input.correctAnswers()), input.explanation(),
                input.category().trim(), input.points(), input.sortOrder());
        return getQuestion(id);
    }

    @Transactional
    public QuestionView updateQuestion(long id, QuestionInput input) {
        requireExists("SELECT COUNT(*) FROM questions WHERE id = ?", id, "Question");
        validateQuestionInput(input);
        requireExists("SELECT COUNT(*) FROM quizzes WHERE id = ?", input.quizId(), "Quiz");
        requireNoPendingAiReview(input.quizId());
        jdbc.update("""
                UPDATE questions SET quiz_id = ?, prompt = ?, question_type = ?, options_json = ?,
                    correct_answer_json = ?, explanation = ?, category = ?, points = ?, sort_order = ?
                WHERE id = ?
                """, input.quizId(), input.prompt().trim(), input.questionType(),
                serialize(input.options()), serialize(input.correctAnswers()), input.explanation(),
                input.category().trim(), input.points(), input.sortOrder(), id);
        return getQuestion(id);
    }

    @Transactional
    public void deleteQuestion(long id) {
        requireExists("SELECT COUNT(*) FROM questions WHERE id = ?", id, "Question");
        Long quizId = jdbc.queryForObject("SELECT quiz_id FROM questions WHERE id = ?", Long.class, id);
        requireNoPendingAiReview(quizId);
        requireNoDependents("""
                SELECT COUNT(*) FROM quiz_attempt_answers answer
                JOIN questions question ON question.id = answer.question_id
                WHERE question.id = ?
                """, id, "Submitted answers exist for this question");
        jdbc.update("DELETE FROM questions WHERE id = ?", id);
    }

    public List<BadgeView> getBadges() {
        return jdbc.query("""
                SELECT id, name, description, icon_url, xp_reward, coin_reward, criteria_json
                FROM badges ORDER BY name, id
                """, (rs, row) -> new BadgeView(rs.getLong("id"), rs.getString("name"),
                rs.getString("description"), rs.getString("icon_url"), rs.getInt("xp_reward"),
                rs.getInt("coin_reward"), parseJson(rs.getString("criteria_json"))));
    }

    @Transactional
    public BadgeView createBadge(BadgeInput input) {
        long id = insertId("""
                INSERT INTO badges (name, description, icon_url, xp_reward, coin_reward, criteria_json)
                VALUES (?, ?, ?, ?, ?, ?)
                """, input.name().trim(), input.description().trim(), input.iconUrl(),
                input.xpReward(), input.coinReward(), serialize(input.criteria()));
        return getBadge(id);
    }

    @Transactional
    public BadgeView updateBadge(long id, BadgeInput input) {
        requireExists("SELECT COUNT(*) FROM badges WHERE id = ?", id, "Badge");
        jdbc.update("""
                UPDATE badges SET name = ?, description = ?, icon_url = ?, xp_reward = ?,
                    coin_reward = ?, criteria_json = ? WHERE id = ?
                """, input.name().trim(), input.description().trim(), input.iconUrl(),
                input.xpReward(), input.coinReward(), serialize(input.criteria()), id);
        return getBadge(id);
    }

    @Transactional
    public void deleteBadge(long id) {
        requireExists("SELECT COUNT(*) FROM badges WHERE id = ?", id, "Badge");
        requireNoDependents("SELECT COUNT(*) FROM achievements WHERE badge_id = ?", id,
                "Awarded badges cannot be deleted");
        jdbc.update("DELETE FROM badges WHERE id = ?", id);
    }

    public List<LearnerView> getLearners() {
        return jdbc.query("""
                SELECT u.id, u.username, p.display_name, u.email
                FROM users u LEFT JOIN profiles p ON p.user_id = u.id
                WHERE u.role = 'STUDENT' ORDER BY p.display_name, u.username
                """, (rs, row) -> new LearnerView(rs.getLong("id"), rs.getString("username"),
                rs.getString("display_name"), rs.getString("email")));
    }

    public List<ChallengeView> getChallenges() {
        return jdbc.query("""
                SELECT c.id, c.user_id, u.username, p.display_name, c.title, c.description,
                       c.target_value, c.current_value, c.challenge_type, c.reward_xp, c.reward_coins,
                       c.period_type, c.starts_at, c.ends_at, c.status
                FROM challenges c JOIN users u ON u.id = c.user_id
                LEFT JOIN profiles p ON p.user_id = u.id
                ORDER BY c.starts_at DESC, c.id DESC
                """, (rs, row) -> new ChallengeView(rs.getLong("id"), rs.getLong("user_id"),
                rs.getString("username"), rs.getString("display_name"), rs.getString("title"),
                rs.getString("description"), rs.getInt("target_value"), rs.getInt("current_value"),
                rs.getString("challenge_type"), rs.getInt("reward_xp"), rs.getInt("reward_coins"),
                rs.getString("period_type"), rs.getTimestamp("starts_at").toInstant(),
                rs.getTimestamp("ends_at").toInstant(), rs.getString("status")));
    }

    @Transactional
    public ChallengeView createChallenge(ChallengeInput input) {
        validateChallengeInput(input);
        requireExists("SELECT COUNT(*) FROM users WHERE id = ? AND role = 'STUDENT'", input.studentId(),
                "Student");
        long id = insertId("""
                INSERT INTO challenges
                    (user_id, title, description, target_value, challenge_type, reward_xp, reward_coins,
                     period_type, starts_at, ends_at, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE')
                """, input.studentId(), input.title().trim(), input.description(), input.targetValue(),
                input.challengeType(), input.rewardXp(), input.rewardCoins(), input.periodType(),
                Timestamp.from(input.startsAt()), Timestamp.from(input.endsAt()));
        notificationService.createOnce(input.studentId(), "NEW_CHALLENGE", "A new challenge is ready",
                input.title().trim(), "NEW_CHALLENGE:" + id);
        return getChallenge(id);
    }

    @Transactional
    public ChallengeView updateChallenge(long id, ChallengeInput input) {
        validateChallengeInput(input);
        requireExists("SELECT COUNT(*) FROM challenges WHERE id = ?", id, "Challenge");
        requireExists("SELECT COUNT(*) FROM users WHERE id = ? AND role = 'STUDENT'", input.studentId(),
                "Student");
        String existingStatus = jdbc.queryForObject("SELECT status FROM challenges WHERE id = ?",
                String.class, id);
        if ("COMPLETED".equals(existingStatus)) {
            throw conflict("Completed challenges cannot be changed");
        }
        jdbc.update("""
                UPDATE challenges SET user_id = ?, title = ?, description = ?, target_value = ?,
                    challenge_type = ?, reward_xp = ?, reward_coins = ?, period_type = ?,
                    starts_at = ?, ends_at = ?
                WHERE id = ?
                """, input.studentId(), input.title().trim(), input.description(), input.targetValue(),
                input.challengeType(), input.rewardXp(), input.rewardCoins(), input.periodType(),
                Timestamp.from(input.startsAt()), Timestamp.from(input.endsAt()), id);
        return getChallenge(id);
    }

    @Transactional
    public void deleteChallenge(long id) {
        requireExists("SELECT COUNT(*) FROM challenges WHERE id = ?", id, "Challenge");
        String status = jdbc.queryForObject("SELECT status FROM challenges WHERE id = ?", String.class, id);
        if ("COMPLETED".equals(status)) {
            throw conflict("Completed challenges cannot be deleted");
        }
        jdbc.update("DELETE FROM challenges WHERE id = ?", id);
    }

    public AnalyticsOverview getAnalytics() {
        List<TopicMastery> topicMastery = jdbc.query("""
                SELECT t.id, t.title, s.name AS subject_name, COUNT(p.id) AS learner_count,
                       COALESCE(AVG(p.mastery_score), 0) AS average_mastery,
                       SUM(CASE WHEN p.status = 'COMPLETED' THEN 1 ELSE 0 END) AS completed_count
                FROM topics t JOIN subjects s ON s.id = t.subject_id
                LEFT JOIN learning_objectives o ON o.topic_id = t.id
                LEFT JOIN progress p ON p.learning_objective_id = o.id
                GROUP BY t.id, t.title, s.name
                ORDER BY s.name, t.title
                """, (rs, row) -> new TopicMastery(rs.getLong("id"), rs.getString("title"),
                rs.getString("subject_name"), rs.getLong("learner_count"),
                rs.getBigDecimal("average_mastery"), rs.getLong("completed_count")));
        List<QuizAccuracy> quizAccuracy = jdbc.query("""
                SELECT q.id, q.title, t.title AS topic_title, COUNT(a.id) AS attempt_count,
                       COALESCE(AVG(a.score_percent), 0) AS average_accuracy
                FROM quizzes q JOIN topics t ON t.id = q.topic_id
                LEFT JOIN quiz_attempts a ON a.quiz_id = q.id AND a.status = 'COMPLETED'
                GROUP BY q.id, q.title, t.title
                ORDER BY q.title
                """, (rs, row) -> new QuizAccuracy(rs.getLong("id"), rs.getString("title"),
                rs.getString("topic_title"), rs.getLong("attempt_count"),
                rs.getBigDecimal("average_accuracy")));
        List<DailyEngagement> engagement = jdbc.query("""
                SELECT CAST(started_at AS DATE) AS activity_date, COUNT(DISTINCT user_id) AS active_learners
                FROM quiz_attempts
                GROUP BY CAST(started_at AS DATE)
                ORDER BY activity_date DESC
                LIMIT 14
                """, (rs, row) -> new DailyEngagement(
                rs.getDate("activity_date").toLocalDate().toString(), rs.getLong("active_learners")));
        return new AnalyticsOverview(
                count("SELECT COUNT(*) FROM users WHERE role = 'STUDENT'"),
                count("SELECT COUNT(DISTINCT user_id) FROM streaks WHERE last_activity_date >= ?",
                        LocalDate.now(ZoneOffset.UTC).minusDays(7)),
                decimal("""
                        SELECT COALESCE(100.0 * SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END)
                            / NULLIF(COUNT(*), 0), 0) FROM progress
                        """),
                decimal("SELECT COALESCE(AVG(score_percent), 0) FROM quiz_attempts WHERE status = 'COMPLETED'"),
                topicMastery, quizAccuracy, engagement);
    }

    private void validateTopicInput(TopicInput input, Long currentId) {
        if (!DIFFICULTIES.contains(input.difficulty()) || !STATUSES.contains(input.status())
                || input.estimatedLearningTimeMinutes() < 1 || input.sortOrder() < 0
                || (input.prerequisiteTopicId() != null && input.prerequisiteTopicId().equals(currentId))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Topic values are invalid");
        }
        requireExists("SELECT COUNT(*) FROM subjects WHERE id = ?", input.subjectId(), "Subject");
        if (input.prerequisiteTopicId() != null) {
            requireExists("SELECT COUNT(*) FROM topics WHERE id = ?", input.prerequisiteTopicId(), "Prerequisite topic");
        }
    }

    private void validateObjectiveInput(ObjectiveInput input, Long currentId) {
        if (!DIFFICULTIES.contains(input.difficulty()) || !STATUSES.contains(input.status())
                || input.estimatedLearningTimeMinutes() < 1 || input.masteryThreshold() == null
                || input.masteryThreshold().compareTo(BigDecimal.ZERO) < 0
                || input.masteryThreshold().compareTo(BigDecimal.valueOf(100)) > 0
                || (input.prerequisiteObjectiveId() != null
                        && input.prerequisiteObjectiveId().equals(currentId))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Learning objective values are invalid");
        }
        requireExists("SELECT COUNT(*) FROM topics WHERE id = ?", input.topicId(), "Topic");
        if (input.prerequisiteObjectiveId() != null) {
            requireExists("SELECT COUNT(*) FROM learning_objectives WHERE id = ?",
                    input.prerequisiteObjectiveId(), "Prerequisite objective");
        }
    }

    private void validateContentInput(ContentInput input) {
        if (!CONTENT_TYPES.contains(input.contentType()) || input.sortOrder() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Learning content values are invalid");
        }
        if (input.title().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Learning content title is required");
        }
    }

    private void validateQuizInput(QuizInput input) {
        if (input.passingScore() == null || input.passingScore().compareTo(BigDecimal.ZERO) < 0
                || input.passingScore().compareTo(BigDecimal.valueOf(100)) > 0
                || input.timeLimitSeconds() < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quiz values are invalid");
        }
    }

    private void validateQuestionInput(QuestionInput input) {
        if (!QUESTION_TYPES.contains(input.questionType()) || input.points() == null
                || input.points().compareTo(BigDecimal.ZERO) <= 0 || input.prompt().isBlank()
                || input.category().isBlank() || input.sortOrder() < 0
                || input.correctAnswers() == null || input.correctAnswers().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Question values are invalid");
        }
        List<String> options = input.options() == null ? List.of() : input.options();
        if ("SHORT_ANSWER".equals(input.questionType())) {
            if (!options.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Short-answer questions do not use options");
            }
        } else if (options.size() < 2 || options.size() > 5
                || input.correctAnswers().stream().anyMatch(answer -> !options.contains(answer))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Choice questions need 2 to 5 options and valid correct answers");
        }
        if ("TRUE_FALSE".equals(input.questionType())
                && !(options.equals(List.of("True", "False")) || options.equals(List.of("False", "True")))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "True/False questions must use the True and False options");
        }
    }

    private void validateChallengeInput(ChallengeInput input) {
        if (!CHALLENGE_TYPES.contains(input.challengeType()) || !CHALLENGE_PERIODS.contains(input.periodType())
                || input.title().isBlank() || input.targetValue() < 1 || input.rewardXp() < 0
                || input.rewardCoins() < 0 || input.startsAt() == null || input.endsAt() == null
                || !input.endsAt().isAfter(input.startsAt())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Challenge values or dates are invalid");
        }
    }

    private void requireNoPendingAiReview(long quizId) {
        String reviewStatus = jdbc.queryForObject("""
                SELECT r.status FROM quizzes q LEFT JOIN ai_content_reviews r ON r.id = q.ai_review_id
                WHERE q.id = ?
                """, String.class, quizId);
        if ("PENDING".equals(reviewStatus) || "REJECTED".equals(reviewStatus)) {
            throw conflict("AI-generated quiz content cannot be changed before approval");
        }
    }

    private SubjectView getSubject(long id) {
        return jdbc.query("SELECT id, name, description FROM subjects WHERE id = ?",
                (rs, row) -> new SubjectView(rs.getLong("id"), rs.getString("name"),
                        rs.getString("description")), id).stream().findFirst()
                .orElseThrow(() -> notFound("Subject"));
    }

    private TopicView getTopic(long id) {
        return jdbc.query("""
                SELECT t.id, t.subject_id, s.name AS subject_name, t.title, t.description, t.sort_order,
                       t.difficulty, t.prerequisite_topic_id, parent.title AS prerequisite_title,
                       t.estimated_learning_time_minutes, t.status
                FROM topics t JOIN subjects s ON s.id = t.subject_id
                LEFT JOIN topics parent ON parent.id = t.prerequisite_topic_id WHERE t.id = ?
                """, (rs, row) -> new TopicView(rs.getLong("id"), rs.getLong("subject_id"),
                rs.getString("subject_name"), rs.getString("title"), rs.getString("description"),
                rs.getInt("sort_order"), rs.getString("difficulty"),
                nullableLong(rs, "prerequisite_topic_id"), rs.getString("prerequisite_title"),
                rs.getInt("estimated_learning_time_minutes"), rs.getString("status")), id)
                .stream().findFirst().orElseThrow(() -> notFound("Topic"));
    }

    private ObjectiveView getObjective(long id) {
        return jdbc.query("""
                SELECT o.id, o.topic_id, t.title AS topic_title, o.code, o.description, o.difficulty,
                       o.prerequisite_objective_id, parent.code AS prerequisite_code,
                       o.estimated_learning_time_minutes, o.status, o.mastery_threshold
                FROM learning_objectives o JOIN topics t ON t.id = o.topic_id
                LEFT JOIN learning_objectives parent ON parent.id = o.prerequisite_objective_id
                WHERE o.id = ?
                """, (rs, row) -> new ObjectiveView(rs.getLong("id"), rs.getLong("topic_id"),
                rs.getString("topic_title"), rs.getString("code"), rs.getString("description"),
                rs.getString("difficulty"), nullableLong(rs, "prerequisite_objective_id"),
                rs.getString("prerequisite_code"), rs.getInt("estimated_learning_time_minutes"),
                rs.getString("status"), rs.getBigDecimal("mastery_threshold")), id)
                .stream().findFirst().orElseThrow(() -> notFound("Learning objective"));
    }

    private ContentView getContentById(long id) {
        return getContent(null).stream().filter(content -> content.id() == id).findFirst()
                .orElseThrow(() -> notFound("Learning content"));
    }

    private QuizView getQuiz(long id) {
        return getQuizzes(null).stream().filter(quiz -> quiz.id() == id).findFirst()
                .orElseThrow(() -> notFound("Quiz"));
    }

    private QuestionView getQuestion(long id) {
        return getQuestions(null).stream().filter(question -> question.id() == id).findFirst()
                .orElseThrow(() -> notFound("Question"));
    }

    private BadgeView getBadge(long id) {
        return jdbc.query("""
                SELECT id, name, description, icon_url, xp_reward, coin_reward, criteria_json
                FROM badges WHERE id = ?
                """, (rs, row) -> new BadgeView(rs.getLong("id"), rs.getString("name"),
                rs.getString("description"), rs.getString("icon_url"), rs.getInt("xp_reward"),
                rs.getInt("coin_reward"), parseJson(rs.getString("criteria_json"))), id)
                .stream().findFirst().orElseThrow(() -> notFound("Badge"));
    }

    private ChallengeView getChallenge(long id) {
        return getChallenges().stream().filter(challenge -> challenge.id() == id).findFirst()
                .orElseThrow(() -> notFound("Challenge"));
    }

    private List<ReferenceView> listReferences(long contentId) {
        return jdbc.query("""
                SELECT id, file_name, content_type, created_at
                FROM learning_content_references WHERE learning_content_id = ?
                ORDER BY created_at, id
                """, (rs, row) -> new ReferenceView(rs.getLong("id"), rs.getString("file_name"),
                rs.getString("content_type"), rs.getTimestamp("created_at").toInstant()), contentId);
    }

    private ReferenceView getReferenceView(long contentId, long referenceId) {
        return jdbc.query("""
                SELECT id, file_name, content_type, created_at
                FROM learning_content_references WHERE id = ? AND learning_content_id = ?
                """, (rs, row) -> new ReferenceView(rs.getLong("id"), rs.getString("file_name"),
                rs.getString("content_type"), rs.getTimestamp("created_at").toInstant()),
                referenceId, contentId).stream().findFirst().orElseThrow(() -> notFound("Reference file"));
    }

    private long insertReference(long contentId, long adminId, String name, String contentType, byte[] data) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO learning_content_references
                        (learning_content_id, uploaded_by, file_name, content_type, file_data)
                    VALUES (?, ?, ?, ?, ?)
                    """, new String[] { "id" });
            statement.setLong(1, contentId);
            statement.setLong(2, adminId);
            statement.setString(3, name.replaceAll("[\\r\\n\\\\/]", "_"));
            statement.setString(4, contentType);
            statement.setBinaryStream(5, new ByteArrayInputStream(data), data.length);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("The database did not return the reference file ID");
        }
        return key.longValue();
    }

    private String safeMediaUrl(String mediaUrl) {
        if (mediaUrl == null || mediaUrl.isBlank()) {
            return null;
        }
        String value = mediaUrl.trim();
        if (!(value.startsWith("https://") || value.startsWith("http://")
                || (value.startsWith("/") && !value.startsWith("//")))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Media links must use HTTP or HTTPS");
        }
        return value;
    }

    private String serialize(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "JSON content could not be saved");
        }
    }

    private JsonNode parseJson(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored content JSON is invalid", exception);
        }
    }

    private long insertId(String sql, Object... args) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(sql, new String[] { "id" });
            for (int index = 0; index < args.length; index++) {
                statement.setObject(index + 1, args[index]);
            }
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("The database did not return the created record ID");
        }
        return key.longValue();
    }

    private void requireExists(String sql, long id, String label) {
        if (count(sql, id) == 0) {
            throw notFound(label);
        }
    }

    private void requireNoDependents(String sql, long id, String message) {
        if (count(sql, id) > 0) {
            throw conflict(message);
        }
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private BigDecimal decimal(String sql) {
        BigDecimal value = jdbc.queryForObject(sql, BigDecimal.class);
        return value == null ? BigDecimal.ZERO : value;
    }

    private Long nullableLong(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private ResponseStatusException notFound(String resource) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, resource + " not found");
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    public record SubjectInput(String name, String description) { }
    public record TopicInput(long subjectId, String title, String description, int sortOrder, String difficulty,
            Long prerequisiteTopicId, int estimatedLearningTimeMinutes, String status) { }
    public record ObjectiveInput(long topicId, String code, String description, String difficulty,
            Long prerequisiteObjectiveId, int estimatedLearningTimeMinutes, String status,
            BigDecimal masteryThreshold) { }
    public record ContentInput(long objectiveId, String title, String contentType, String body,
            String mediaUrl, JsonNode interactiveData, int sortOrder) { }
    public record QuizInput(long topicId, String title, String description, BigDecimal passingScore,
            int timeLimitSeconds, boolean published) { }
    public record QuestionInput(long quizId, String prompt, String questionType, List<String> options,
            List<String> correctAnswers, String explanation, String category, BigDecimal points, int sortOrder) { }
    public record BadgeInput(String name, String description, String iconUrl, int xpReward,
            int coinReward, JsonNode criteria) { }
    public record ChallengeInput(long studentId, String title, String description, String challengeType,
            int targetValue, int rewardXp, int rewardCoins, String periodType, Instant startsAt, Instant endsAt) { }

    public record SubjectView(long id, String name, String description) { }
    public record TopicView(long id, long subjectId, String subjectName, String title, String description,
            int sortOrder, String difficulty, Long prerequisiteTopicId, String prerequisiteTitle,
            int estimatedLearningTimeMinutes, String status) { }
    public record ObjectiveView(long id, long topicId, String topicTitle, String code, String description,
            String difficulty, Long prerequisiteObjectiveId, String prerequisiteCode,
            int estimatedLearningTimeMinutes, String status, BigDecimal masteryThreshold) { }
    public record ContentView(long id, long objectiveId, String objectiveCode, String title, String contentType,
            String body, String mediaUrl, JsonNode interactiveData, int sortOrder, Long aiReviewId,
            String aiReviewStatus, List<ReferenceView> references) { }
    public record ReferenceView(long id, String fileName, String contentType, Instant createdAt) { }
    public record ReferenceDownload(long id, String fileName, String contentType, byte[] data) { }
    public record QuizView(long id, long topicId, String topicTitle, String title, String description,
            BigDecimal passingScore, int timeLimitSeconds, boolean published, int questionCount,
            Long aiReviewId, String aiReviewStatus) { }
    public record QuestionView(long id, long quizId, String quizTitle, String prompt, String questionType,
            JsonNode options, JsonNode correctAnswers, String explanation, String category,
            BigDecimal points, int sortOrder) { }
    public record BadgeView(long id, String name, String description, String iconUrl, int xpReward,
            int coinReward, JsonNode criteria) { }
    public record LearnerView(long id, String username, String displayName, String email) { }
    public record ChallengeView(long id, long studentId, String username, String displayName, String title,
            String description, int targetValue, int currentValue, String challengeType, int rewardXp,
            int rewardCoins, String periodType, Instant startsAt, Instant endsAt, String status) { }
    public record AdminOverview(long learners, long subjects, long topics, long objectives, long quizzes,
            long pendingAiDrafts, long activeChallenges, long activeLearners7Days, String systemStatus) { }
    public record TopicMastery(long topicId, String topicTitle, String subjectName, long learnerCount,
            BigDecimal averageMastery, long completedObjectives) { }
    public record QuizAccuracy(long quizId, String quizTitle, String topicTitle, long attemptCount,
            BigDecimal averageAccuracy) { }
    public record DailyEngagement(String date, long activeLearners) { }
    public record AnalyticsOverview(long learners, long activeLearners7Days, BigDecimal overallCompletionPercent,
            BigDecimal averageQuizAccuracy, List<TopicMastery> topicMastery,
            List<QuizAccuracy> quizAccuracy, List<DailyEngagement> engagement) { }
}
