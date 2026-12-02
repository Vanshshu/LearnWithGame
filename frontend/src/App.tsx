import { lazy, Suspense } from "react";
import { BrowserRouter, Link, Route, Routes } from "react-router-dom";
import { AuthGuard, RoleGuard } from "./auth/Guards";
import { AdminLayout, StudentLayout } from "./components/Layouts";
import { StatusPanel, StatusPanel as RouteLoading } from "./components/StatusPanel";
import { useAuth } from "./auth/AuthContext";
import { translate } from "./i18n/messages";

const LoginPage = lazy(() => import("./pages/AuthPages").then((pages) => ({ default: pages.LoginPage })));
const SignupPage = lazy(() => import("./pages/AuthPages").then((pages) => ({ default: pages.SignupPage })));
const ForgotPasswordPage = lazy(() => import("./pages/AuthPages").then((pages) => ({ default: pages.ForgotPasswordPage })));
const ResetPasswordPage = lazy(() => import("./pages/AuthPages").then((pages) => ({ default: pages.ResetPasswordPage })));
const DashboardPage = lazy(() => import("./pages/StudentPages").then((pages) => ({ default: pages.DashboardPage })));
const SubjectsPage = lazy(() => import("./pages/StudentPages").then((pages) => ({ default: pages.SubjectsPage })));
const SubjectDetailPage = lazy(() => import("./pages/StudentPages").then((pages) => ({ default: pages.SubjectDetailPage })));
const TopicDetailPage = lazy(() => import("./pages/StudentPages").then((pages) => ({ default: pages.TopicDetailPage })));
const LearningPage = lazy(() => import("./pages/LearningQuizPages").then((pages) => ({ default: pages.LearningPage })));
const QuizPage = lazy(() => import("./pages/LearningQuizPages").then((pages) => ({ default: pages.QuizPage })));
const QuizResultPage = lazy(() => import("./pages/LearningQuizPages").then((pages) => ({ default: pages.QuizResultPage })));
const ProgressPage = lazy(() => import("./pages/EngagementPages").then((pages) => ({ default: pages.ProgressPage })));
const AchievementsPage = lazy(() => import("./pages/EngagementPages").then((pages) => ({ default: pages.AchievementsPage })));
const ChallengesPage = lazy(() => import("./pages/EngagementPages").then((pages) => ({ default: pages.ChallengesPage })));
const NotificationsPage = lazy(() => import("./pages/EngagementPages").then((pages) => ({ default: pages.NotificationsPage })));
const RecommendationsPage = lazy(() => import("./pages/EngagementPages").then((pages) => ({ default: pages.RecommendationsPage })));
const AiTutorPage = lazy(() => import("./pages/AiPages").then((pages) => ({ default: pages.AiTutorPage })));
const AdminAiContentPage = lazy(() => import("./pages/AiPages").then((pages) => ({ default: pages.AdminAiContentPage })));
const ProfilePage = lazy(() => import("./pages/AccountPages").then((pages) => ({ default: pages.ProfilePage })));
const SettingsPage = lazy(() => import("./pages/AccountPages").then((pages) => ({ default: pages.SettingsPage })));
const AdminOverviewPage = lazy(() => import("./pages/AdminPages").then((pages) => ({ default: pages.AdminOverviewPage })));
const AdminSubjectsPage = lazy(() => import("./pages/AdminPages").then((pages) => ({ default: pages.AdminSubjectsPage })));
const AdminTopicsPage = lazy(() => import("./pages/AdminPages").then((pages) => ({ default: pages.AdminTopicsPage })));
const AdminObjectivesPage = lazy(() => import("./pages/AdminPages").then((pages) => ({ default: pages.AdminObjectivesPage })));
const AdminContentPage = lazy(() => import("./pages/AdminPages").then((pages) => ({ default: pages.AdminContentPage })));
const AdminCreateContentPage = lazy(() => import("./pages/AdminPages").then((pages) => ({ default: pages.AdminCreateContentPage })));
const AdminQuizzesPage = lazy(() => import("./pages/AdminPages").then((pages) => ({ default: pages.AdminQuizzesPage })));
const AdminQuestionsPage = lazy(() => import("./pages/AdminPages").then((pages) => ({ default: pages.AdminQuestionsPage })));
const AdminBadgesPage = lazy(() => import("./pages/AdminPages").then((pages) => ({ default: pages.AdminBadgesPage })));
const AdminChallengesPage = lazy(() => import("./pages/AdminPages").then((pages) => ({ default: pages.AdminChallengesPage })));
const AdminAnalyticsPage = lazy(() => import("./pages/AdminPages").then((pages) => ({ default: pages.AdminAnalyticsPage })));

export function App() {
  return (
    <BrowserRouter>
      <Suspense fallback={<RouteLoading kind="loading" />}>
      <Routes>
        <Route path="/" element={<HomePage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/signup" element={<SignupPage />} />
        <Route path="/forgot-password" element={<ForgotPasswordPage />} />
        <Route path="/reset-password" element={<ResetPasswordPage />} />
        <Route element={<AuthGuard />}>
          <Route element={<RoleGuard role="STUDENT" />}>
            <Route element={<StudentLayout />}>
              <Route element={<DashboardPage />} path="dashboard" />
              <Route element={<SubjectsPage />} path="subjects" />
              <Route element={<SubjectDetailPage />} path="subjects/:id" />
              <Route element={<TopicDetailPage />} path="topics/:id" />
              <Route element={<LearningPage />} path="learn/:id" />
              <Route element={<QuizPage />} path="quiz/:id" />
              <Route element={<QuizResultPage />} path="quiz/:id/result" />
              <Route element={<ProgressPage />} path="progress" />
              <Route element={<AchievementsPage />} path="achievements" />
              <Route element={<ChallengesPage />} path="challenges" />
              <Route element={<RecommendationsPage />} path="recommendations" />
              <Route element={<NotificationsPage />} path="notifications" />
              <Route element={<AiTutorPage />} path="ai-tutor" />
              <Route element={<ProfilePage />} path="profile" />
              <Route element={<SettingsPage />} path="settings" />
            </Route>
          </Route>
          <Route element={<RoleGuard role="ADMIN" />}>
            <Route element={<AdminLayout />}>
              <Route element={<AdminAiContentPage />} path="admin/ai-content" />
              <Route element={<AdminOverviewPage />} path="admin" />
              <Route element={<AdminSubjectsPage />} path="admin/subjects" />
              <Route element={<AdminTopicsPage />} path="admin/topics" />
              <Route element={<AdminObjectivesPage />} path="admin/objectives" />
              <Route element={<AdminContentPage />} path="admin/content" />
              <Route element={<AdminCreateContentPage />} path="admin/content/create" />
              <Route element={<AdminQuizzesPage />} path="admin/quizzes" />
              <Route element={<AdminQuestionsPage />} path="admin/questions" />
              <Route element={<AdminBadgesPage />} path="admin/badges" />
              <Route element={<AdminChallengesPage />} path="admin/challenges" />
              <Route element={<AdminAnalyticsPage />} path="admin/analytics" />
            </Route>
          </Route>
        </Route>
        <Route path="*" element={<NotFoundPage />} />
      </Routes>
      </Suspense>
    </BrowserRouter>
  );
}

function HomePage() {
  const { status, user } = useAuth();
  const homePath = user?.role === "ADMIN" ? "/admin" : "/dashboard";

  return (
    <main className="min-h-screen bg-paper">
      <header className="mx-auto flex max-w-7xl items-center justify-between px-4 py-5 sm:px-6">
        <Link className="flex items-center gap-3 font-bold text-ink" to="/">
          <span className="flex h-10 w-10 items-center justify-center rounded-2xl bg-leaf text-lg text-white">✿</span>
          {translate("appName")}
        </Link>
        <div className="flex items-center gap-2">
          {status === "authenticated" ? (
            <Link className="button-primary min-h-10 px-4 py-2" to={homePath}>
              {translate("dashboard")}
            </Link>
          ) : (
            <>
              <Link className="button-secondary min-h-10 px-4 py-2" to="/login">
                {translate("login")}
              </Link>
              <Link className="button-primary min-h-10 px-4 py-2" to="/signup">
                {translate("signup")}
              </Link>
            </>
          )}
        </div>
      </header>
      <section className="mx-auto grid max-w-7xl gap-10 px-4 py-16 sm:px-6 sm:py-24 md:grid-cols-[1.2fr_0.8fr] md:items-center">
        <div>
          <p className="mb-4 inline-flex rounded-full bg-white px-4 py-2 text-sm font-medium text-leaf shadow-sm">
            {translate("lightweight")}
          </p>
          <h1 className="max-w-2xl text-4xl font-bold leading-tight tracking-tight text-ink sm:text-6xl">
            {translate("welcome")}
          </h1>
          <p className="mt-5 max-w-xl text-lg leading-8 text-slate-600">
            {translate("homeDescription")}
          </p>
          <div className="mt-8 flex flex-wrap gap-3">
            <Link className="button-primary" to={status === "authenticated" ? homePath : "/signup"}>
              {translate("startLearning")}
            </Link>
            <Link className="button-secondary" to="/subjects">
              {translate("exploreSubjects")}
            </Link>
          </div>
        </div>
        <div className="rounded-[2rem] border border-emerald-100 bg-white p-8 shadow-sm sm:p-10">
          <div aria-hidden="true" className="mb-6 flex h-20 w-20 items-center justify-center rounded-3xl bg-emerald-50 text-4xl">
            🌱
          </div>
          <h2 className="text-xl font-semibold text-ink">{translate("calmPlaceTitle")}</h2>
          <p className="mt-3 leading-7 text-slate-600">
            {translate("calmPlaceDescription")}
          </p>
        </div>
      </section>
    </main>
  );
}

function NotFoundPage() {
  return (
    <main className="mx-auto flex min-h-screen max-w-xl flex-col justify-center px-4">
      <StatusPanel
        kind="empty"
        title={translate("pageNotFound")}
        description={translate("pageNotFoundDescription")}
      />
      <Link className="mt-5 text-center font-semibold text-leaf hover:underline" to="/">
        {translate("home")}
      </Link>
    </main>
  );
}
