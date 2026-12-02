package edu.rural.learning.auth;

import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import edu.rural.learning.domain.Role;
import edu.rural.learning.domain.User;
import edu.rural.learning.ai.AiProvider;
import edu.rural.learning.ai.AiProviderException;
import edu.rural.learning.repository.ProfileRepository;
import edu.rural.learning.repository.ProgressRepository;
import edu.rural.learning.repository.StreakRepository;
import edu.rural.learning.repository.UserRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.ArgumentCaptor;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:learning-auth;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.sql.init.mode=always",
        "spring.jpa.defer-datasource-initialization=true",
        "app.auth.jwt.secret=phase-two-test-secret-with-at-least-32-bytes",
        "app.auth.jwt.expiration=PT1H",
        "app.auth.password-reset.expiration=PT30M",
        "app.auth.password-reset.url=https://learning.example/reset-password",
        "app.auth.password-reset.from=no-reply@example.test"
})
class AuthFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProfileRepository profileRepository;

    @Autowired
    private StreakRepository streakRepository;

    @Autowired
    private ProgressRepository progressRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockBean
    private JavaMailSender mailSender;

    @MockBean
    private AiProvider aiProvider;

    @Test
    void signupInitializesStudentAndPrivateRecordsAndProtectsRoleNamespaces() throws Exception {
        String suffix = UUID.randomUUID().toString();
        long objectiveId = createLearningObjective(suffix);
        String email = "student-" + suffix + "@example.test";

        MvcResult signupResult = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson("learner-" + suffix, email, "Correct-Horse-123", "Learner")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role", is("STUDENT")))
                .andReturn();

        JsonNode signup = objectMapper.readTree(signupResult.getResponse().getContentAsString());
        String accessToken = signup.get("accessToken").asText();
        User user = userRepository.findByEmail(email).orElseThrow();
        assertEquals(Role.STUDENT, user.getRole());
        assertNotEquals("Correct-Horse-123", user.getPasswordHash());
        assertTrue(passwordEncoder.matches("Correct-Horse-123", user.getPasswordHash()));
        assertTrue(profileRepository.findById(user.getId()).isPresent());
        assertTrue(streakRepository.existsByUserId(user.getId()));
        assertTrue(progressRepository.findAllByUserIdOrderById(user.getId()).stream()
                .anyMatch(progress -> progress.getLearningObjectiveId().equals(objectiveId)));

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(accessToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email", is(email)));

        String otherUsername = "other-learner-" + suffix;
        MvcResult otherSignupResult = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson(otherUsername, "other-" + email, "Correct-Horse-123", "Other learner")))
                .andExpect(status().isCreated())
                .andReturn();
        Long otherUserId = objectMapper.readTree(otherSignupResult.getResponse().getContentAsString())
                .get("user").get("id").asLong();
        jdbcTemplate.update("UPDATE progress SET status = 'IN_PROGRESS' WHERE user_id = ?", otherUserId);

        MvcResult ownProgress = mockMvc.perform(get("/api/student/progress?userId=" + otherUserId)
                        .header("Authorization", bearer(accessToken)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode progressRows = objectMapper.readTree(ownProgress.getResponse().getContentAsString());
        assertTrue(progressRows.isArray());
        for (JsonNode progress : progressRows) {
            assertEquals("NOT_STARTED", progress.get("status").asText());
        }
        mockMvc.perform(get("/api/admin/private").header("Authorization", bearer(accessToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error", is("FORBIDDEN")));
        mockMvc.perform(get("/api/student/progress"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", is("UNAUTHORIZED")));
    }

    @Test
    void rejectsDuplicateEmailsAndInvalidCredentialsWithClearErrors() throws Exception {
        String suffix = UUID.randomUUID().toString();
        String email = "duplicate-" + suffix + "@example.test";
        String username = "duplicate-" + suffix;
        mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson(username, email, "Correct-Horse-123", "Learner")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson("other-" + suffix, email.toUpperCase(java.util.Locale.ROOT),
                                "Correct-Horse-123", "Learner")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error", is("ACCOUNT_ALREADY_EXISTS")));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + username + "\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", is("INVALID_CREDENTIALS")));
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + email.toUpperCase(java.util.Locale.ROOT)
                                + "\",\"password\":\"Correct-Horse-123\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void dailyLoginRewardIsServerValidatedAndCannotBeFarmedByRepeatedLogins() throws Exception {
        String suffix = UUID.randomUUID().toString();
        String username = "daily-login-" + suffix;
        String email = "daily-login-" + suffix + "@example.test";
        mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson(username, email, "Correct-Horse-123", "Daily learner")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + username + "\",\"password\":\"Correct-Horse-123\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + username + "\",\"password\":\"Correct-Horse-123\"}"))
                .andExpect(status().isOk());

        long userId = userRepository.findByEmail(email).orElseThrow().getId();
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM xp_transactions WHERE user_id = ? AND source_type = 'DAILY_LOGIN'",
                Integer.class, userId));
        assertEquals(10, jdbcTemplate.queryForObject(
                "SELECT coins FROM profiles WHERE user_id = ?", Integer.class, userId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT current_days FROM streaks WHERE user_id = ?", Integer.class, userId));
    }

    @Test
    void adminChallengeCreationUsesFixedRewardAndNotifiesOnlyTheTargetStudent() throws Exception {
        String suffix = UUID.randomUUID().toString();
        MvcResult signupResult = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson("challenge-student-" + suffix,
                                "challenge-student-" + suffix + "@example.test",
                                "Correct-Horse-123", "Challenge learner")))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode signup = objectMapper.readTree(signupResult.getResponse().getContentAsString());
        long studentId = signup.get("user").get("id").asLong();
        String studentToken = signup.get("accessToken").asText();

        User admin = userRepository.save(User.create(
                "challenge-admin-" + suffix, "challenge-admin-" + suffix + "@example.test",
                passwordEncoder.encode("Admin-Correct-123"), Role.ADMIN));
        MvcResult adminLogin = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + admin.getUsername()
                                + "\",\"password\":\"Admin-Correct-123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String adminToken = objectMapper.readTree(adminLogin.getResponse().getContentAsString())
                .get("accessToken").asText();

        String request = objectMapper.writeValueAsString(Map.of(
                "studentId", studentId,
                "title", "Practice three lessons",
                "description", "Complete three lessons this week.",
                "challengeType", "LESSONS_COMPLETED",
                "targetValue", 3,
                "startsAt", java.time.Instant.now().minusSeconds(60).toString(),
                "endsAt", java.time.Instant.now().plusSeconds(86400).toString()));
        MvcResult challengeResult = mockMvc.perform(post("/api/admin/challenges")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rewardXp", is(50)))
                .andReturn();
        long challengeId = objectMapper.readTree(challengeResult.getResponse().getContentAsString())
                .get("id").asLong();
        assertEquals(50, jdbcTemplate.queryForObject(
                "SELECT reward_xp FROM challenges WHERE id = ?", Integer.class, challengeId));
        assertEquals(1, jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM notifications
                WHERE user_id = ? AND notification_type = 'NEW_CHALLENGE'
                """, Integer.class, studentId));
        mockMvc.perform(post("/api/admin/challenges")
                        .header("Authorization", bearer(studentToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isForbidden());
    }

    @Test
    void protectedAdminCrudCoversCurriculumContentQuizzesBadgesChallengesAndReferences() throws Exception {
        String suffix = UUID.randomUUID().toString();
        MvcResult signupResult = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson("admin-crud-student-" + suffix,
                                "admin-crud-student-" + suffix + "@example.test",
                                "Correct-Horse-123", "Admin CRUD learner")))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode signup = objectMapper.readTree(signupResult.getResponse().getContentAsString());
        long studentId = signup.get("user").get("id").asLong();
        String studentToken = signup.get("accessToken").asText();
        User admin = userRepository.save(User.create(
                "console-admin-" + suffix, "console-admin-" + suffix + "@example.test",
                passwordEncoder.encode("Admin-Correct-123"), Role.ADMIN));
        MvcResult adminLogin = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + admin.getUsername()
                                + "\",\"password\":\"Admin-Correct-123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String adminToken = objectMapper.readTree(adminLogin.getResponse().getContentAsString())
                .get("accessToken").asText();
        String adminAuth = bearer(adminToken);

        mockMvc.perform(get("/api/admin/subjects"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/subjects").header("Authorization", bearer(studentToken)))
                .andExpect(status().isForbidden());

        MvcResult orphanSubject = mockMvc.perform(post("/api/admin/subjects")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Temporary " + suffix))))
                .andExpect(status().isCreated())
                .andReturn();
        long orphanSubjectId = objectMapper.readTree(orphanSubject.getResponse().getContentAsString())
                .get("id").asLong();
        mockMvc.perform(delete("/api/admin/subjects/" + orphanSubjectId)
                        .header("Authorization", adminAuth))
                .andExpect(status().isNoContent());

        MvcResult subjectResult = mockMvc.perform(post("/api/admin/subjects")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Science " + suffix, "description", "A test subject"))))
                .andExpect(status().isCreated())
                .andReturn();
        long subjectId = objectMapper.readTree(subjectResult.getResponse().getContentAsString())
                .get("id").asLong();
        mockMvc.perform(put("/api/admin/subjects/" + subjectId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Science revised " + suffix, "description", "Updated subject"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description", is("Updated subject")));

        MvcResult topicResult = mockMvc.perform(post("/api/admin/topics")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "subjectId", subjectId, "title", "Topic " + suffix,
                                "description", "A managed topic", "sortOrder", 0,
                                "difficulty", "BEGINNER", "estimatedLearningTimeMinutes", 20,
                                "status", "PUBLISHED"))))
                .andExpect(status().isCreated())
                .andReturn();
        long topicId = objectMapper.readTree(topicResult.getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(put("/api/admin/topics/" + topicId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "subjectId", subjectId, "title", "Updated topic " + suffix,
                                "sortOrder", 1, "difficulty", "ADVANCED",
                                "estimatedLearningTimeMinutes", 30, "status", "PUBLISHED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.difficulty", is("ADVANCED")));

        MvcResult objectiveResult = mockMvc.perform(post("/api/admin/objectives")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "topicId", topicId, "code", "ADMIN-" + suffix,
                                "description", "An approved objective for managed content.",
                                "difficulty", "INTERMEDIATE", "estimatedLearningTimeMinutes", 15,
                                "status", "PUBLISHED", "masteryThreshold", 70))))
                .andExpect(status().isCreated())
                .andReturn();
        long objectiveId = objectMapper.readTree(objectiveResult.getResponse().getContentAsString())
                .get("id").asLong();
        mockMvc.perform(put("/api/admin/objectives/" + objectiveId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "topicId", topicId, "code", "ADMIN-" + suffix,
                                "description", "Updated approved objective.",
                                "difficulty", "ADVANCED", "estimatedLearningTimeMinutes", 18,
                                "status", "PUBLISHED", "masteryThreshold", 75))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.masteryThreshold", is(75.0)));

        MvcResult contentResult = mockMvc.perform(post("/api/admin/content")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "objectiveId", objectiveId, "title", "Reading section",
                                "contentType", "EXPLANATION", "body", "A clear explanation.",
                                "sortOrder", 0))))
                .andExpect(status().isCreated())
                .andReturn();
        long contentId = objectMapper.readTree(contentResult.getResponse().getContentAsString())
                .get("id").asLong();
        MockMultipartFile reference = new MockMultipartFile(
                "file", "lesson-notes.txt", "text/plain", "Approved reference notes".getBytes(
                        java.nio.charset.StandardCharsets.UTF_8));
        MvcResult referenceResult = mockMvc.perform(multipart(
                        "/api/admin/content/" + contentId + "/references")
                        .file(reference)
                        .header("Authorization", adminAuth))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName", is("lesson-notes.txt")))
                .andReturn();
        long referenceId = objectMapper.readTree(referenceResult.getResponse().getContentAsString())
                .get("id").asLong();
        mockMvc.perform(get("/api/admin/content/" + contentId + "/references/" + referenceId)
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(content().string("Approved reference notes"));
        mockMvc.perform(get("/api/student/learning-objectives/" + objectiveId + "/content")
                        .header("Authorization", bearer(studentToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections[0].references[0].fileName", is("lesson-notes.txt")));
        mockMvc.perform(get("/api/student/learning-content-references/" + referenceId)
                        .header("Authorization", bearer(studentToken)))
                .andExpect(status().isOk())
                .andExpect(content().string("Approved reference notes"));
        mockMvc.perform(delete("/api/admin/content/" + contentId + "/references/" + referenceId)
                        .header("Authorization", adminAuth))
                .andExpect(status().isNoContent());
        mockMvc.perform(put("/api/admin/content/" + contentId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "objectiveId", objectiveId, "title", "Revised section",
                                "contentType", "SUMMARY", "body", "A short summary.",
                                "sortOrder", 1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title", is("Revised section")));

        MvcResult quizResult = mockMvc.perform(post("/api/admin/quizzes")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "topicId", topicId, "title", "Practice quiz " + suffix,
                                "description", "A managed quiz.", "passingScore", 70,
                                "timeLimitSeconds", 300, "published", false))))
                .andExpect(status().isCreated())
                .andReturn();
        long quizId = objectMapper.readTree(quizResult.getResponse().getContentAsString()).get("id").asLong();
        MvcResult questionResult = mockMvc.perform(post("/api/admin/questions")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "quizId", quizId, "prompt", "Choose the right answer.",
                                "questionType", "MULTIPLE_CHOICE", "options", List.of("A", "B"),
                                "correctAnswers", List.of("A"), "explanation", "A is correct.",
                                "category", "Recall", "points", 1, "sortOrder", 0))))
                .andExpect(status().isCreated())
                .andReturn();
        long questionId = objectMapper.readTree(questionResult.getResponse().getContentAsString())
                .get("id").asLong();
        mockMvc.perform(put("/api/admin/questions/" + questionId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "quizId", quizId, "prompt", "Updated question.",
                                "questionType", "TRUE_FALSE", "options", List.of("True", "False"),
                                "correctAnswers", List.of("True"), "explanation", "This is true.",
                                "category", "Reasoning", "points", 2, "sortOrder", 1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questionType", is("TRUE_FALSE")));
        mockMvc.perform(delete("/api/admin/questions/" + questionId).header("Authorization", adminAuth))
                .andExpect(status().isNoContent());
        mockMvc.perform(put("/api/admin/quizzes/" + quizId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "topicId", topicId, "title", "Published quiz " + suffix,
                                "passingScore", 80, "timeLimitSeconds", 180, "published", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published", is(true)));
        mockMvc.perform(delete("/api/admin/quizzes/" + quizId).header("Authorization", adminAuth))
                .andExpect(status().isNoContent());

        MvcResult badgeResult = mockMvc.perform(post("/api/admin/badges")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Custom badge " + suffix, "description", "A custom achievement.",
                                "xpReward", 10, "coinReward", 5, "criteria", Map.of("completedObjectives", 2)))))
                .andExpect(status().isCreated())
                .andReturn();
        long badgeId = objectMapper.readTree(badgeResult.getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(put("/api/admin/badges/" + badgeId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Custom badge revised " + suffix, "description", "Updated achievement.",
                                "xpReward", 20, "coinReward", 12))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coinReward", is(12)));
        mockMvc.perform(delete("/api/admin/badges/" + badgeId).header("Authorization", adminAuth))
                .andExpect(status().isNoContent());

        String challengeInput = objectMapper.writeValueAsString(Map.of(
                "studentId", studentId, "title", "Weekly learning goal " + suffix,
                "challengeType", "LESSONS_COMPLETED", "targetValue", 2,
                "rewardXp", 75, "rewardCoins", 30, "periodType", "WEEKLY",
                "startsAt", java.time.Instant.now().minusSeconds(60).toString(),
                "endsAt", java.time.Instant.now().plusSeconds(86400).toString()));
        MvcResult challengeResult = mockMvc.perform(post("/api/admin/challenges")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(challengeInput))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rewardXp", is(75)))
                .andExpect(jsonPath("$.rewardCoins", is(30)))
                .andReturn();
        long challengeId = objectMapper.readTree(challengeResult.getResponse().getContentAsString()).get("id").asLong();
        assertEquals("WEEKLY", jdbcTemplate.queryForObject(
                "SELECT period_type FROM challenges WHERE id = ?", String.class, challengeId));
        mockMvc.perform(get("/api/admin/challenges").header("Authorization", adminAuth))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/admin/challenges/" + challengeId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(challengeInput.replace("Weekly learning goal", "Edited weekly goal")))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/admin/challenges/" + challengeId).header("Authorization", adminAuth))
                .andExpect(status().isNoContent());
        MvcResult rewardChallengeResult = mockMvc.perform(post("/api/admin/challenges")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "studentId", studentId, "title", "Reward verification " + suffix,
                                "challengeType", "LESSONS_COMPLETED", "targetValue", 1,
                                "rewardXp", 75, "rewardCoins", 30, "periodType", "DAILY",
                                "startsAt", java.time.Instant.now().minusSeconds(60).toString(),
                                "endsAt", java.time.Instant.now().plusSeconds(86400).toString()))))
                .andExpect(status().isCreated())
                .andReturn();
        long rewardChallengeId = objectMapper.readTree(rewardChallengeResult.getResponse().getContentAsString())
                .get("id").asLong();
        long xpBefore = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM xp_transactions WHERE user_id = ?", Long.class, studentId);
        int coinsBefore = jdbcTemplate.queryForObject(
                "SELECT coins FROM profiles WHERE user_id = ?", Integer.class, studentId);
        mockMvc.perform(post("/api/student/learning-objectives/" + objectiveId + "/complete")
                        .header("Authorization", bearer(studentToken)))
                .andExpect(status().isOk());
        assertEquals(xpBefore + 120, jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM xp_transactions WHERE user_id = ?", Long.class, studentId));
        assertEquals(coinsBefore + 150, jdbcTemplate.queryForObject(
                "SELECT coins FROM profiles WHERE user_id = ?", Integer.class, studentId));
        assertEquals("COMPLETED", jdbcTemplate.queryForObject(
                "SELECT status FROM challenges WHERE id = ?", String.class, rewardChallengeId));
        mockMvc.perform(post("/api/student/learning-objectives/" + objectiveId + "/complete")
                        .header("Authorization", bearer(studentToken)))
                .andExpect(status().isOk());
        assertEquals(xpBefore + 120, jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM xp_transactions WHERE user_id = ?", Long.class, studentId));
        assertEquals(coinsBefore + 150, jdbcTemplate.queryForObject(
                "SELECT coins FROM profiles WHERE user_id = ?", Integer.class, studentId));
        mockMvc.perform(get("/api/admin/overview").header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemStatus", is("ONLINE")));
        mockMvc.perform(get("/api/admin/analytics").header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topicMastery").isArray())
                .andExpect(jsonPath("$.quizAccuracy").isArray())
                .andExpect(jsonPath("$.engagement").isArray());
    }

    @Test
    void studentProfileSettingsValidateOwnershipAndKeepCurrentSessionAfterPasswordChange() throws Exception {
        String suffix = UUID.randomUUID().toString();
        String username = "profile-" + suffix;
        MvcResult signupResult = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson(username, "profile-" + suffix + "@example.test",
                                "Correct-Horse-123", "Profile learner")))
                .andExpect(status().isCreated())
                .andReturn();
        String token = objectMapper.readTree(signupResult.getResponse().getContentAsString())
                .get("accessToken").asText();
        String auth = bearer(token);

        mockMvc.perform(get("/api/student/profile").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName", is("Profile learner")))
                .andExpect(jsonPath("$.preferredLanguage", is("en")))
                .andExpect(jsonPath("$.level", is(1)));
        mockMvc.perform(put("/api/student/profile")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Updated learner\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName", is("Updated learner")));
        mockMvc.perform(put("/api/student/settings/language")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"language\":\"or\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferredLanguage", is("or")));
        mockMvc.perform(put("/api/student/settings/language")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"language\":\"fr\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/student/settings/password")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Wrong-Password-1\",\"newPassword\":\"Updated-Horse-456\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/student/settings/password")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Correct-Horse-123\",\"newPassword\":\"Updated-Horse-456\"}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/student/profile").header("Authorization", auth))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + username + "\",\"password\":\"Updated-Horse-456\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void logoutRevokesTokenAndPasswordResetUsesEmailedOneTimeToken() throws Exception {
        String suffix = UUID.randomUUID().toString();
        String username = "reset-" + suffix;
        String email = "reset-" + suffix + "@example.test";
        MvcResult signupResult = mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson(username, email, "Correct-Horse-123", "Learner")))
                .andExpect(status().isCreated())
                .andReturn();
        String initialToken = objectMapper.readTree(signupResult.getResponse().getContentAsString())
                .get("accessToken").asText();

        mockMvc.perform(post("/api/auth/logout").header("Authorization", bearer(initialToken)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(initialToken)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(
                        "If an account exists for that email, password reset instructions will be sent."));
        ArgumentCaptor<SimpleMailMessage> mailCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(mailCaptor.capture());
        String resetUrl = mailCaptor.getValue().getText().lines()
                .filter(line -> line.startsWith("https://learning.example/reset-password?token="))
                .findFirst().orElseThrow();
        String resetToken = resetUrl.substring(resetUrl.indexOf("?token=") + 7);

        mockMvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + resetToken + "\",\"newPassword\":\"New-Correct-Horse-456\"}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + username + "\",\"password\":\"New-Correct-Horse-456\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + resetToken + "\",\"newPassword\":\"Another-Horse-789\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("INVALID_REQUEST")));
    }

    @Test
    void adminCanEnterAdminNamespaceButStudentCannot() throws Exception {
        String suffix = UUID.randomUUID().toString();
        User admin = userRepository.save(User.create(
                "admin-" + suffix,
                "admin-" + suffix + "@example.test",
                passwordEncoder.encode("Admin-Correct-123"),
                Role.ADMIN));
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + admin.getUsername()
                                + "\",\"password\":\"Admin-Correct-123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String adminToken = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .get("accessToken").asText();

        mockMvc.perform(get("/api/admin/private").header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/student/progress").header("Authorization", bearer(adminToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void learningContentAndDashboardAreStudentOnlyAndUseTheCurrentStudentsData() throws Exception {
        String suffix = UUID.randomUUID().toString();
        long objectiveId = createLearningObjective(suffix);
        Long topicId = jdbcTemplate.queryForObject(
                "SELECT topic_id FROM learning_objectives WHERE id = ?", Long.class, objectiveId);
        Long subjectId = jdbcTemplate.queryForObject(
                "SELECT subject_id FROM topics WHERE id = ?", Long.class, topicId);
        jdbcTemplate.update("""
                UPDATE topics
                SET difficulty = 'INTERMEDIATE', estimated_learning_time_minutes = 35
                WHERE id = ?
                """, topicId);
        jdbcTemplate.update("""
                UPDATE learning_objectives
                SET difficulty = 'ADVANCED', estimated_learning_time_minutes = 20
                WHERE id = ?
                """, objectiveId);

        String username = "phase4-" + suffix;
        String email = "phase4-" + suffix + "@example.test";
        MvcResult signupResult = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson(username, email, "Correct-Horse-123", "Phase Four Learner")))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode signup = objectMapper.readTree(signupResult.getResponse().getContentAsString());
        String token = signup.get("accessToken").asText();
        long userId = signup.get("user").get("id").asLong();

        String otherUsername = "phase4-other-" + suffix;
        MvcResult otherSignupResult = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson(otherUsername, "phase4-other-" + suffix + "@example.test",
                                "Correct-Horse-123", "Other Learner")))
                .andExpect(status().isCreated())
                .andReturn();
        long otherUserId = objectMapper.readTree(otherSignupResult.getResponse().getContentAsString())
                .get("user").get("id").asLong();

        jdbcTemplate.update("UPDATE progress SET status = 'COMPLETED' WHERE user_id = ? AND learning_objective_id = ?",
                otherUserId, objectiveId);
        jdbcTemplate.update("UPDATE profiles SET coins = 27 WHERE user_id = ?", userId);
        jdbcTemplate.update("""
                INSERT INTO xp_transactions (user_id, amount, source_type, reason)
                VALUES (?, 125, 'QUIZ', 'Phase 4 dashboard test')
                """, userId);

        JsonNode subjects = objectMapper.readTree(mockMvc.perform(get("/api/student/subjects")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        JsonNode subject = findById(subjects, subjectId);
        assertEquals(1, subject.get("totalTopics").asInt());
        assertEquals(0, subject.get("progressPercent").asInt());

        mockMvc.perform(get("/api/student/subjects/" + subjectId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topics[0].difficulty", is("INTERMEDIATE")))
                .andExpect(jsonPath("$.topics[0].estimatedLearningTimeMinutes", is(35)));
        mockMvc.perform(get("/api/student/topics/" + topicId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.objectives[0].difficulty", is("ADVANCED")))
                .andExpect(jsonPath("$.objectives[0].progressStatus", is("NOT_STARTED")));

        mockMvc.perform(get("/api/student/dashboard").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.welcomeName", is("Phase Four Learner")))
                .andExpect(jsonPath("$.xp", is(125)))
                .andExpect(jsonPath("$.coins", is(27)))
                .andExpect(jsonPath("$.overallProgressPercent", is(0)))
                .andExpect(jsonPath("$.recentQuizResults").isArray())
                .andExpect(jsonPath("$.recentAchievements").isArray())
                .andExpect(jsonPath("$.subjectProgress").isArray());
        MvcResult progressResult = mockMvc.perform(
                        get("/api/student/engagement/progress").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalXp", is(125)))
                .andExpect(jsonPath("$.coins", is(27)))
                .andExpect(jsonPath("$.dailyXp.length()", is(7)))
                .andReturn();
        JsonNode topicMastery = objectMapper.readTree(progressResult.getResponse().getContentAsString())
                .get("topicMastery");
        boolean includesOwnTopic = false;
        for (JsonNode mastery : topicMastery) {
            if (("Topic " + suffix).equals(mastery.get("topicTitle").asText())) {
                includesOwnTopic = true;
                break;
            }
        }
        assertTrue(includesOwnTopic);
        mockMvc.perform(get("/api/student/engagement/achievements").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
        mockMvc.perform(get("/api/student/engagement/challenges").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
        mockMvc.perform(get("/api/student/engagement/notifications").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        User admin = userRepository.save(User.create(
                "phase4-admin-" + suffix, "phase4-admin-" + suffix + "@example.test",
                passwordEncoder.encode("Admin-Correct-123"), Role.ADMIN));
        MvcResult adminLogin = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + admin.getUsername()
                                + "\",\"password\":\"Admin-Correct-123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String adminToken = objectMapper.readTree(adminLogin.getResponse().getContentAsString())
                .get("accessToken").asText();
        mockMvc.perform(get("/api/student/dashboard").header("Authorization", bearer(adminToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/student/dashboard"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void learningSectionsAndQuizAttemptsArePrivateAndGradedOnTheServer() throws Exception {
        String suffix = UUID.randomUUID().toString();
        long objectiveId = createLearningObjective(suffix);
        Long topicId = jdbcTemplate.queryForObject(
                "SELECT topic_id FROM learning_objectives WHERE id = ?", Long.class, objectiveId);
        jdbcTemplate.update("""
                INSERT INTO learning_contents
                    (learning_objective_id, title, content_type, body, sort_order)
                VALUES (?, 'Explanation', 'EXPLANATION', 'A short lesson explanation.', 1)
                """, objectiveId);
        jdbcTemplate.update("""
                INSERT INTO learning_contents
                    (learning_objective_id, title, content_type, body, interactive_data_json, sort_order)
                VALUES (?, 'Practice check', 'INTERACTIVE_PRACTICE', 'Choose the correct idea.',
                        '{"question":"Which is correct?","options":["A","B"],"correctAnswer":"A"}', 2)
                """, objectiveId);

        jdbcTemplate.update("""
                INSERT INTO quizzes
                    (topic_id, title, description, passing_score, time_limit_seconds, is_published)
                VALUES (?, 'Phase Five Quiz', 'Quiz test', 60, 600, TRUE)
                """, topicId);
        Long quizId = jdbcTemplate.queryForObject(
                "SELECT id FROM quizzes WHERE title = 'Phase Five Quiz'", Long.class);
        jdbcTemplate.update("""
                INSERT INTO questions
                    (quiz_id, prompt, question_type, options_json, correct_answer_json, explanation, points, sort_order)
                VALUES (?, 'Choose A', 'MULTIPLE_CHOICE', '["A","B"]', '"A"', 'A is correct.', 1, 1)
                """, quizId);
        jdbcTemplate.update("""
                INSERT INTO questions
                    (quiz_id, prompt, question_type, options_json, correct_answer_json, explanation, points, sort_order)
                VALUES (?, 'The sky is blue.', 'TRUE_FALSE', '["True","False"]', 'true',
                        'This statement is generally true.', 2, 2)
                """, quizId);
        jdbcTemplate.update("""
                INSERT INTO questions
                    (quiz_id, prompt, question_type, correct_answer_json, explanation, points, sort_order)
                VALUES (?, 'Name the largest ocean.', 'SHORT_ANSWER', '["Pacific Ocean","Pacific"]',
                        'The Pacific Ocean is the largest.', 3, 3)
                """, quizId);
        List<Long> questionIds = jdbcTemplate.query(
                "SELECT id FROM questions WHERE quiz_id = ? ORDER BY sort_order",
                (rs, rowNum) -> rs.getLong(1), quizId);

        String username = "phase5-" + suffix;
        MvcResult signupResult = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson(username, "phase5-" + suffix + "@example.test",
                                "Correct-Horse-123", "Phase Five Learner")))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode signup = objectMapper.readTree(signupResult.getResponse().getContentAsString());
        String token = signup.get("accessToken").asText();
        long userId = signup.get("user").get("id").asLong();

        mockMvc.perform(get("/api/student/learning-objectives/" + objectiveId + "/content")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.length()", is(2)))
                .andExpect(jsonPath("$.sections[1].interactiveData.question", is("Which is correct?")));
        jdbcTemplate.update("""
                INSERT INTO challenges
                    (user_id, title, challenge_type, target_value, reward_xp, starts_at, ends_at)
                VALUES (?, 'Complete a lesson', 'LESSONS_COMPLETED', 1, 50,
                        DATEADD('SECOND', -1, CURRENT_TIMESTAMP), DATEADD('DAY', 1, CURRENT_TIMESTAMP))
                """, userId);
        mockMvc.perform(post("/api/student/learning-objectives/" + objectiveId + "/complete")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed", is(true)));
        mockMvc.perform(post("/api/student/learning-objectives/" + objectiveId + "/complete")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk());
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM xp_transactions WHERE user_id = ? AND reward_key = ?",
                Integer.class, userId, "LESSON_COMPLETION:" + objectiveId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM xp_transactions WHERE user_id = ? AND reward_key LIKE 'CHALLENGE_COMPLETION:%'",
                Integer.class, userId));
        assertEquals("COMPLETED", jdbcTemplate.queryForObject(
                "SELECT status FROM challenges WHERE user_id = ?", String.class, userId));
        assertEquals(1, jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM notifications
                WHERE user_id = ? AND notification_type = 'CHALLENGE_COMPLETED'
                """, Integer.class, userId));

        mockMvc.perform(get("/api/student/quizzes/" + quizId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions.length()", is(3)))
                .andExpect(jsonPath("$.questions[0].correctAnswers").doesNotExist())
                .andExpect(jsonPath("$.questions[0].explanation").doesNotExist());
        MvcResult startResult = mockMvc.perform(post("/api/student/quizzes/" + quizId + "/attempts")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeLimitSeconds", is(600)))
                .andReturn();
        long attemptId = objectMapper.readTree(startResult.getResponse().getContentAsString())
                .get("attemptId").asLong();
        String answers = objectMapper.writeValueAsString(Map.of("answers", List.of(
                Map.of("questionId", questionIds.get(0), "answer", "A"),
                Map.of("questionId", questionIds.get(1), "answer", "true"),
                Map.of("questionId", questionIds.get(2), "answer", "pacific ocean"))));
        mockMvc.perform(post("/api/student/quiz-attempts/" + attemptId + "/submit")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(answers))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scorePercent", is(100.0)))
                .andExpect(jsonPath("$.accuracyPercent", is(100.0)))
                .andExpect(jsonPath("$.passed", is(true)))
                .andExpect(jsonPath("$.questions[0].correct", is(true)))
                .andExpect(jsonPath("$.questions[0].explanation", is("A is correct.")))
                .andExpect(jsonPath("$.topicPerformance.topicTitle", is("Topic " + suffix)))
                .andExpect(jsonPath("$.recommendedNextAction.action", is("INCREASE_DIFFICULTY")))
                .andExpect(jsonPath("$.recommendedNextAction.message").value(
                        org.hamcrest.Matchers.containsString("Your quiz score was 100%")));
        long quizUserId = signup.get("user").get("id").asLong();
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM xp_transactions WHERE user_id = ? AND reward_key = ?",
                Integer.class, quizUserId, "QUIZ_COMPLETION:" + quizId));
        assertEquals(1, jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM achievements a
                JOIN badges b ON b.id = a.badge_id
                WHERE a.user_id = ? AND b.name = 'Perfect Score'
                """, Integer.class, quizUserId));
        mockMvc.perform(get("/api/student/engagement/recommendations").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].rationale").value(
                        org.hamcrest.Matchers.containsString("No incorrect question categories were recorded")));
        assertEquals("COMPLETED", jdbcTemplate.queryForObject(
                "SELECT status FROM progress WHERE learning_objective_id = ? AND user_id = "
                        + "(SELECT id FROM users WHERE username = ?)",
                String.class, objectiveId, username));

        String otherUsername = "phase5-other-" + suffix;
        MvcResult otherSignup = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson(otherUsername, "phase5-other-" + suffix + "@example.test",
                                "Correct-Horse-123", "Other Learner")))
                .andExpect(status().isCreated())
                .andReturn();
        String otherToken = objectMapper.readTree(otherSignup.getResponse().getContentAsString())
                .get("accessToken").asText();
        mockMvc.perform(get("/api/student/quiz-attempts/" + attemptId)
                        .header("Authorization", bearer(otherToken)))
                .andExpect(status().isNotFound());

        MvcResult secondAttempt = mockMvc.perform(post("/api/student/quizzes/" + quizId + "/attempts")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn();
        long expiredAttemptId = objectMapper.readTree(secondAttempt.getResponse().getContentAsString())
                .get("attemptId").asLong();
        jdbcTemplate.update("""
                UPDATE quiz_attempts SET started_at = DATEADD('SECOND', -601, CURRENT_TIMESTAMP)
                WHERE id = ?
                """, expiredAttemptId);
        mockMvc.perform(post("/api/student/quiz-attempts/" + expiredAttemptId + "/submit")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(answers))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeExpired", is(true)))
                .andExpect(jsonPath("$.questions[0].correct", is(false)));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM xp_transactions WHERE user_id = ? AND reward_key = ?",
                Integer.class, quizUserId, "QUIZ_COMPLETION:" + quizId));
        mockMvc.perform(get("/api/student/engagement/recommendations?userId=" + quizUserId)
                        .header("Authorization", bearer(otherToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void aiTutorValidatesStructuredOutputScopesApprovedObjectiveAndFallsBackOnProviderFailure() throws Exception {
        String suffix = UUID.randomUUID().toString();
        long objectiveId = createLearningObjective(suffix);
        Long topicId = jdbcTemplate.queryForObject(
                "SELECT topic_id FROM learning_objectives WHERE id = ?", Long.class, objectiveId);
        String otherSuffix = UUID.randomUUID().toString();
        createLearningObjective(otherSuffix);
        String username = "tutor-" + suffix;
        MvcResult signupResult = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson(username, "tutor-" + suffix + "@example.test",
                                "Correct-Horse-123", "Tutor learner")))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode signup = objectMapper.readTree(signupResult.getResponse().getContentAsString());
        String token = signup.get("accessToken").asText();
        long userId = signup.get("user").get("id").asLong();

        when(aiProvider.generateJson(any(AiProvider.AiProviderRequest.class)))
                .thenReturn("{\"text\":\"Here is a simple explanation.\"}");
        mockMvc.perform(post("/api/student/ai-tutor/ask")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"objectiveId\":" + objectiveId + ",\"topicId\":" + topicId
                                + ",\"action\":\"EXPLANATION\",\"question\":\"Explain this simply.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available", is(true)))
                .andExpect(jsonPath("$.content.text", is("Here is a simple explanation.")));
        ArgumentCaptor<AiProvider.AiProviderRequest> promptCaptor =
                ArgumentCaptor.forClass(AiProvider.AiProviderRequest.class);
        verify(aiProvider).generateJson(promptCaptor.capture());
        assertTrue(promptCaptor.getValue().systemPrompt().contains("objective-" + suffix));
        assertTrue(promptCaptor.getValue().userPrompt().contains("Learn test objective"));
        assertTrue(!promptCaptor.getValue().systemPrompt().contains("objective-" + otherSuffix));
        assertEquals("SUCCESS", jdbcTemplate.queryForObject(
                "SELECT result_status FROM ai_interactions WHERE user_id = ?", String.class, userId));
        assertEquals(objectiveId, jdbcTemplate.queryForObject(
                "SELECT learning_objective_id FROM ai_interactions WHERE user_id = ?", Long.class, userId));

        when(aiProvider.generateJson(any(AiProvider.AiProviderRequest.class)))
                .thenReturn("{\"text\":\"Malformed shape\",\"unexpected\":\"must be rejected\"}");
        mockMvc.perform(post("/api/student/ai-tutor/ask")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"objectiveId\":" + objectiveId
                                + ",\"action\":\"SUMMARY\",\"question\":\"Summarize.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available", is(false)))
                .andExpect(jsonPath("$.fallbackMessage").isNotEmpty())
                .andExpect(jsonPath("$.content.text").isNotEmpty());

        org.mockito.Mockito.doThrow(new AiProviderException("provider timeout"))
                .when(aiProvider).generateJson(any(AiProvider.AiProviderRequest.class));
        mockMvc.perform(post("/api/student/ai-tutor/ask")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"objectiveId\":" + objectiveId + ",\"topicId\":" + (topicId + 999)
                                + ",\"action\":\"HINT\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/student/ai-tutor/ask")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"objectiveId\":" + objectiveId + ",\"action\":\"HINT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available", is(false)));
        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ai_interactions WHERE user_id = ?", Integer.class, userId));
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ai_interactions WHERE user_id = ? AND result_status = 'FALLBACK'",
                Integer.class, userId));
    }

    @Test
    void aiGeneratedLessonsAndQuizzesRemainHiddenUntilAdminApproval() throws Exception {
        String suffix = UUID.randomUUID().toString();
        long objectiveId = createLearningObjective(suffix);
        Long topicId = jdbcTemplate.queryForObject(
                "SELECT topic_id FROM learning_objectives WHERE id = ?", Long.class, objectiveId);
        MvcResult studentSignup = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupJson("review-student-" + suffix,
                                "review-student-" + suffix + "@example.test",
                                "Correct-Horse-123", "Review learner")))
                .andExpect(status().isCreated())
                .andReturn();
        String studentToken = objectMapper.readTree(studentSignup.getResponse().getContentAsString())
                .get("accessToken").asText();
        User admin = userRepository.save(User.create(
                "review-admin-" + suffix, "review-admin-" + suffix + "@example.test",
                passwordEncoder.encode("Admin-Correct-123"), Role.ADMIN));
        MvcResult adminLogin = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + admin.getUsername()
                                + "\",\"password\":\"Admin-Correct-123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String adminToken = objectMapper.readTree(adminLogin.getResponse().getContentAsString())
                .get("accessToken").asText();

        String lessonJson = """
                {"title":"Objective lesson","sections":[
                  {"contentType":"EXPLANATION","title":"Explanation","body":"Explain the approved idea."},
                  {"contentType":"EXAMPLE","title":"Example","body":"An everyday example."},
                  {"contentType":"SUMMARY","title":"Summary","body":"Review the approved idea."}
                ]}
                """;
        when(aiProvider.generateJson(any(AiProvider.AiProviderRequest.class))).thenReturn(lessonJson);
        MvcResult lessonResult = mockMvc.perform(post("/api/admin/ai-content/lessons")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"objectiveId\":" + objectiveId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("PENDING")))
                .andExpect(jsonPath("$.available", is(true)))
                .andReturn();
        long lessonReviewId = objectMapper.readTree(lessonResult.getResponse().getContentAsString())
                .get("reviewId").asLong();
        mockMvc.perform(get("/api/student/learning-objectives/" + objectiveId + "/content")
                        .header("Authorization", bearer(studentToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.length()", is(0)));
        mockMvc.perform(get("/api/admin/ai-content/reviews?status=PENDING")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content.sections.length()", is(3)));
        mockMvc.perform(post("/api/admin/ai-content/reviews/" + lessonReviewId + "/approve")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/student/learning-objectives/" + objectiveId + "/content")
                        .header("Authorization", bearer(studentToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.length()", is(3)));

        String quizJson = """
                {"title":"Objective quiz","description":"Practice the objective.","questions":[
                  {"questionType":"MULTIPLE_CHOICE","category":"Core","prompt":"Choose the correct idea.",
                   "options":["A","B"],"correctAnswers":["A"],"explanation":"A matches the objective.","points":1},
                  {"questionType":"TRUE_FALSE","category":"Core","prompt":"The objective is approved.",
                   "options":["True","False"],"correctAnswers":["True"],"explanation":"This is true.","points":1},
                  {"questionType":"SHORT_ANSWER","category":"Core","prompt":"Explain the objective.",
                   "options":[],"correctAnswers":["A valid explanation"],"explanation":"Use the main idea.","points":1}
                ]}
                """;
        when(aiProvider.generateJson(any(AiProvider.AiProviderRequest.class))).thenReturn(quizJson);
        MvcResult quizResult = mockMvc.perform(post("/api/admin/ai-content/quizzes")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"objectiveId\":" + objectiveId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("PENDING")))
                .andReturn();
        long quizReviewId = objectMapper.readTree(quizResult.getResponse().getContentAsString())
                .get("reviewId").asLong();
        Long quizId = jdbcTemplate.queryForObject(
                "SELECT id FROM quizzes WHERE ai_review_id = ?", Long.class, quizReviewId);
        mockMvc.perform(get("/api/student/quizzes/" + quizId)
                        .header("Authorization", bearer(studentToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/admin/ai-content/reviews/" + quizReviewId + "/approve")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/student/quizzes/" + quizId)
                        .header("Authorization", bearer(studentToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions.length()", is(3)))
                .andExpect(jsonPath("$.questions[0].correctAnswers").doesNotExist());
        assertEquals(topicId, jdbcTemplate.queryForObject(
                "SELECT topic_id FROM quizzes WHERE id = ?", Long.class, quizId));
    }

    private JsonNode findById(JsonNode rows, long id) {
        for (JsonNode row : rows) {
            if (row.get("id").asLong() == id) {
                return row;
            }
        }
        throw new AssertionError("Expected subject was not returned");
    }

    private long createLearningObjective(String suffix) {
        jdbcTemplate.update("INSERT INTO subjects (name) VALUES (?)", "Subject " + suffix);
        Long subjectId = jdbcTemplate.queryForObject("SELECT id FROM subjects WHERE name = ?",
                Long.class, "Subject " + suffix);
        jdbcTemplate.update("INSERT INTO topics (subject_id, title) VALUES (?, ?)", subjectId, "Topic " + suffix);
        Long topicId = jdbcTemplate.queryForObject("SELECT id FROM topics WHERE subject_id = ?",
                Long.class, subjectId);
        jdbcTemplate.update(
                "INSERT INTO learning_objectives (topic_id, code, description) VALUES (?, ?, ?)",
                topicId, "objective-" + suffix, "Learn test objective");
        return jdbcTemplate.queryForObject("SELECT id FROM learning_objectives WHERE code = ?",
                Long.class, "objective-" + suffix);
    }

    private String signupJson(String username, String email, String password, String displayName) {
        return "{\"username\":\"" + username + "\",\"email\":\"" + email
                + "\",\"password\":\"" + password + "\",\"displayName\":\"" + displayName + "\"}";
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
