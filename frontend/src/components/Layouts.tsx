import { Link, NavLink, Outlet, useNavigate } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";
import {
  translate,
  type MessageKey,
} from "../i18n/messages";

const studentLinks: Array<{ to: string; label: MessageKey }> = [
  { to: "/dashboard", label: "dashboard" },
  { to: "/subjects", label: "subjects" },
  { to: "/progress", label: "progress" },
  { to: "/achievements", label: "achievements" },
  { to: "/challenges", label: "challenges" },
  { to: "/recommendations", label: "recommendations" },
  { to: "/ai-tutor", label: "aiTutor" },
  { to: "/notifications", label: "notifications" },
  { to: "/profile", label: "profile" },
  { to: "/settings", label: "settings" },
];

const adminLinks: Array<{ to: string; label: MessageKey }> = [
  { to: "/admin", label: "admin" },
  { to: "/admin/subjects", label: "adminSubjects" },
  { to: "/admin/topics", label: "adminTopics" },
  { to: "/admin/objectives", label: "adminObjectives" },
  { to: "/admin/content", label: "adminContent" },
  { to: "/admin/content/create", label: "adminCreateContent" },
  { to: "/admin/quizzes", label: "adminQuizzes" },
  { to: "/admin/questions", label: "adminQuestions" },
  { to: "/admin/badges", label: "adminBadges" },
  { to: "/admin/challenges", label: "adminChallenges" },
  { to: "/admin/ai-content", label: "adminAiContent" },
  { to: "/admin/analytics", label: "adminAnalytics" },
];

export function StudentLayout() {
  return <ApplicationLayout links={studentLinks} spaceLabel="studentSpace" />;
}

export function AdminLayout() {
  return <ApplicationLayout links={adminLinks} spaceLabel="adminSpace" />;
}

function ApplicationLayout({
  links,
  spaceLabel,
}: {
  links: Array<{ to: string; label: MessageKey }>;
  spaceLabel: MessageKey;
}) {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const homePath = spaceLabel === "adminSpace" ? "/admin" : "/dashboard";

  async function handleLogout() {
    try {
      await logout();
    } catch {
      navigate("/login", { replace: true, state: { message: translate("logoutError") } });
      return;
    }
    navigate("/login", { replace: true });
  }

  return (
    <div className="min-h-screen bg-paper">
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-3 px-4 py-4 sm:px-6">
          <Link className="flex items-center gap-3" to={homePath}>
            <span className="flex h-10 w-10 items-center justify-center rounded-2xl bg-leaf text-lg text-white">
              ✿
            </span>
            <span>
              <span className="block font-bold text-ink">{translate("appName")}</span>
              <span className="text-xs text-slate-500">{translate(spaceLabel)}</span>
            </span>
          </Link>
          <div className="flex items-center gap-3">
            <span className="hidden text-sm text-slate-600 sm:inline">{user?.username}</span>
            <button className="button-secondary min-h-10 px-3 py-2" onClick={() => void handleLogout()}>
              {translate("logout")}
            </button>
          </div>
        </div>
        <nav
          aria-label={translate(spaceLabel)}
          className="mx-auto flex max-w-7xl gap-2 overflow-x-auto px-4 pb-3 sm:px-6"
        >
          {links.map(({ to, label }) => (
            <NavLink
              className={({ isActive }) =>
                `shrink-0 rounded-full px-3 py-2 text-sm transition-colors ${
                  isActive ? "bg-leaf text-white" : "text-slate-600 hover:bg-paper hover:text-ink"
                }`
              }
              end={to === "/admin" || to === "/dashboard"}
              key={to}
              to={to}
            >
              {translate(label)}
            </NavLink>
          ))}
        </nav>
      </header>
      <main className="mx-auto max-w-7xl px-4 py-6 sm:px-6 sm:py-10">
        <Outlet />
      </main>
      <footer className="mx-auto max-w-7xl px-4 pb-6 text-xs text-slate-500 sm:px-6">
        {translate("lightweight")}
      </footer>
    </div>
  );
}
