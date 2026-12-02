# Gamified Learning Platform For Rural Education

The project provides a MySQL schema and Spring Boot backend for a gamified learning platform. It uses Java 17, Spring Boot, Spring Data JPA, Spring Security, Bean Validation, and MySQL Connector/J.

## Run locally

1. Create a MySQL 8 database/user, then run `src/main/resources/db/schema.sql` with a MySQL client. The script creates and selects `gamified_learning`, including the auth-session and password-reset tables.
2. Set `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and a strong random `JWT_SECRET` (at least 32 bytes). Defaults are provided for local development; replace the development JWT secret before deployment.
3. Configure `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SMTP_AUTH`, `MAIL_SMTP_STARTTLS`, `MAIL_FROM`, and `PASSWORD_RESET_URL` for password-reset email delivery.
4. Run `mvn spring-boot:run` from the project directory.

For an existing database, apply the missing migrations in order: `src/main/resources/db/migration-phase2-auth.sql` (if Phase 2 has not been applied), then `src/main/resources/db/migration-phase4-learning.sql`, `src/main/resources/db/migration-phase5-learning.sql`, `src/main/resources/db/migration-phase6-gamification.sql`, `src/main/resources/db/migration-phase7-ai-content.sql`, and `src/main/resources/db/migration-phase8-admin-console.sql`. Phase 4 adds topic/objective difficulty, prerequisites, estimated learning time, publication status, and student coin balances. Phase 5 adds interactive learning data, quiz time limits and explanations, and persisted quiz answers/time taken. Phase 6 adds quiz categories and recommendation links, idempotent XP rewards, challenge types, notification deduplication, and the standard achievement badges. Phase 7 adds scoped AI interaction records and pending content-review records/links. Phase 8 adds badge coin rewards, challenge periods/reward coins, and uploaded lesson-reference storage. The application validates mapped JPA tables against the schema at startup (`ddl-auto: validate`); it does not generate or modify tables.

## Phase 2 authentication

- `POST /api/auth/signup` accepts `username`, `email`, `password`, and `displayName`; public signup always creates a `STUDENT`. User, profile, streak, starting progress for existing learning objectives, and JWT session are created transactionally.
- `POST /api/auth/login` accepts `identifier` (username or email) and `password`.
- `POST /api/auth/logout` revokes the current bearer token. `GET /api/auth/me` returns the authenticated account.
- `POST /api/auth/forgot-password` accepts an email and always returns the same generic response. If the account exists, a single-use reset token is emailed. Only a SHA-256 hash is stored; links expire after 30 minutes by default.
- `POST /api/auth/reset-password` accepts `token` and `newPassword`; success invalidates all existing sessions for that account.
- Send JWTs using `Authorization: Bearer <token>`. Requests are stateless at the Spring Security layer; a persisted token identifier supports logout/revocation. `/api/student/**` requires the STUDENT role, while `/api/admin/**` requires ADMIN.
- `GET /api/student/progress`, `/api/student/dashboard`, `/api/student/subjects`, `/api/student/subjects/{id}`, and `/api/student/topics/{id}` only use the authenticated student's records. The user ID is taken from the verified token rather than client input.
- `GET /api/student/learning-objectives/{id}/content` returns the lesson sections and navigation; `POST /api/student/learning-objectives/{id}/complete` records the student's completion.
- `GET /api/student/quizzes/{id}` returns published quiz questions without answer keys. Start an attempt with `POST /api/student/quizzes/{id}/attempts`, submit the answers to `POST /api/student/quiz-attempts/{attemptId}/submit`, and retrieve its saved result with `GET /api/student/quiz-attempts/{attemptId}`. Grading, time limits, scores, and progress updates are enforced by the backend and scoped to the current student.
- Student quiz results create explainable, user-scoped adaptive recommendations; thresholds are configurable under `app.adaptive-score.thresholds` in `application.yml`. XP and coin rewards are assigned only by the backend and use unique reward keys to prevent duplicate farming. Students can view `/api/student/engagement/progress`, `/achievements`, `/challenges`, `/recommendations`, and `/notifications`; notification read state is updated through the corresponding PATCH routes.
- The student AI tutor is available at `/ai-tutor` and `POST /api/student/ai-tutor/ask`. Requests select a published learning objective; the server supplies its subject/topic context and rejects a mismatched topic. The tutor supports explanations, examples, hints, incorrect-answer breakdowns, extra practice, summaries, revision, and recommendations. Interactions are recorded with their objective scope and whether provider output or a safe fallback was returned.
- Admins can generate objective-scoped lesson and quiz drafts using `POST /api/admin/ai-content/lessons` and `/quizzes`, list review items with `GET /api/admin/ai-content/reviews?status=PENDING`, and approve or reject drafts with the corresponding review routes. Generated content remains unavailable to students until approved.
- The protected admin console at `/admin` provides overview metrics, curriculum and content management, quiz/question editing, badge and challenge reward management, AI-draft review, and learner/platform analytics. Its APIs live under `/api/admin/**` and require the ADMIN role. Content reference files can be uploaded to `/api/admin/content/{contentId}/references` (PDF, text, Markdown, PNG, JPEG, or WebP, up to 5 MB); students can download references only when their linked objective/topic is published and any AI review is approved.
- Students can view and update `/api/student/profile`, persist `en`, `hi`, or `or` using `/api/student/settings/language`, and change their password using `/api/student/settings/password` after confirming the current password. The active session remains valid while other sessions are revoked.
- To enable the OpenAI-compatible server-side provider, configure `AI_ENDPOINT`, `AI_API_KEY`, and `AI_MODEL`, and optionally `AI_CONNECT_TIMEOUT`/`AI_READ_TIMEOUT`. Keep provider credentials in backend environment configuration only; never use a `VITE_` variable for a secret. With provider settings unset or the provider unavailable, the tutor returns a contextual fallback and records the interaction as `FALLBACK`.
- Admins can create a student-specific challenge with `POST /api/admin/challenges`. Challenge completion has a fixed 50 XP reward; the frontend cannot set XP or coins.
- Invalid credentials return `401`, role/authorization failures return `403`, duplicate accounts return `409`, and validation failures return `400` with structured error details. Reset requests do not reveal whether an email is registered.

CSRF is disabled only for the stateless bearer-token API; do not move authentication tokens to cookies without revisiting the CSRF configuration. SMTP delivery failures are logged without disclosing whether the email address is registered.

## Frontend

The React/TypeScript/Tailwind application is in `frontend/`. From that directory, run `npm install`, then `npm run dev`; Vite proxies `/api` to the Spring Boot server at `http://localhost:8081`. Set `VITE_API_BASE_URL` when the API is served elsewhere. Configure `PASSWORD_RESET_URL` to the frontend's `/reset-password` route for emailed reset links. For cross-origin deployments, set `CORS_ALLOWED_ORIGINS` on Spring Boot to the exact frontend origin(s). Run `npm run build` to type-check and create the production bundle. Route pages are lazy-loaded; approved lesson responses are cached per learner in browser storage for up to six hours and invalidated when lesson content or AI review decisions change. UI copy is organized in `frontend/src/i18n/messages.ts`; English currently falls back for the prepared Hindi and Odia locale keys.

Adaptive score bands are configurable using `ADAPTIVE_SCORE_LOW_MAX`, `ADAPTIVE_SCORE_MEDIUM_MAX`, and `ADAPTIVE_SCORE_HIGH_MAX`. Defaults classify 0–49 as below expectations, 50–69 as developing, 70–89 as proficient, and 90–100 as advanced.

## Viva walkthrough: tables and relationships

- **Identity:** `users` stores login identity and the only supported roles, `STUDENT` and `ADMIN`. `profiles` is an optional one-to-one extension of a user account.
- **Curriculum:** each `subject` contains ordered `topics`; topics contain `learning_objectives`, and objectives contain ordered `learning_contents`.
- **Assessment:** a quiz belongs to a topic and contains ordered questions. `quiz_attempts` records a user's attempt, score, and lifecycle.
- **Learning history:** `progress` records mastery per user and objective, with a unique user/objective pair.
- **Gamification:** `badges` are reusable award definitions; `achievements` links users to earned badges. `xp_transactions` records the XP ledger, `streaks` stores a user's current/longest streak, and `challenges` tracks an individual user's target.
- **Personalization and communication:** `recommendations` links a user to an optional topic/content target; `ai_interactions` stores user interaction records; `notifications` stores user-facing messages and read state.
- All tables have primary keys and microsecond-precision `created_at`/`updated_at` audit timestamps. Foreign keys enforce ownership and curriculum relationships; indexes support user history, ordered curriculum/assessment queries, and unread notifications.

The backend maps identity and authentication records in JPA and exposes student learning/dashboard and quiz APIs over the SQL learning-domain tables. The frontend provides public authentication screens, student dashboard and subject/topic browsing, section-based lessons, timed quizzes and result review, a topic-scoped AI tutor, admin AI-content review, guarded student/admin route shells, and reusable loading/error/empty states.
