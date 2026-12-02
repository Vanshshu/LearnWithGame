import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { ApiError, apiRequest, getAccessToken } from "../api/client";
import { StatusPanel } from "../components/StatusPanel";

interface ProgressOverview {
  currentLevel: number;
  totalXp: number;
  coins: number;
  currentStreak: number;
  overallProgressPercent: number;
  topicMastery: Array<{
    topicId: number;
    topicTitle: string;
    subjectName: string;
    masteryPercent: number;
    objectiveCount: number;
    completedObjectives: number;
  }>;
  dailyXp: Array<{ date: string; xpEarned: number }>;
  recentTransactions: Array<{
    id: number;
    amount: number;
    sourceType: string;
    reason: string;
    createdAt: string;
  }>;
}

interface Achievement {
  id: number;
  name: string;
  description: string;
  xpReward: number;
  coinReward: number;
  earnedAt: string;
}

interface Challenge {
  id: number;
  title: string;
  description: string | null;
  challengeType: string;
  targetValue: number;
  currentValue: number;
  rewardXp: number;
  rewardCoins: number;
  periodType: string;
  startsAt: string;
  endsAt: string;
  status: string;
}

interface Recommendation {
  id: number;
  type: string;
  rationale: string;
  relevanceScore: number | null;
  status: string;
  createdAt: string;
  topicId: number | null;
  topicTitle: string | null;
  subjectName: string | null;
  difficulty: string | null;
}

interface Notification {
  id: number;
  type: string;
  title: string;
  message: string;
  readAt: string | null;
  createdAt: string;
}

function useEngagementResource<T>(path: string) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);
  const token = getAccessToken();

  useEffect(() => {
    let active = true;
    setData(null);
    setError(null);
    if (!token) {
      setError("Your session has expired. Please log in again.");
      return () => {
        active = false;
      };
    }

    void apiRequest<T>(path, { token })
      .then((result) => {
        if (active) setData(result);
      })
      .catch((cause: unknown) => {
        if (!active) return;
        setError(
          cause instanceof ApiError && cause.status === 403
            ? "You do not have permission to view this information."
            : "We could not load this information. Please try again.",
        );
      });

    return () => {
      active = false;
    };
  }, [path, token, attempt]);

  return { data, error, retry: () => setAttempt((value) => value + 1) };
}

function ResourceState({
  error,
  retry,
}: {
  error: string | null;
  retry: () => void;
}) {
  if (!error) return <StatusPanel kind="loading" />;
  return <StatusPanel kind="error" description={error} onRetry={retry} />;
}

function ProgressBar({ value }: { value: number }) {
  const progress = Math.max(0, Math.min(100, value));
  return (
    <div
      aria-label={`${progress}% complete`}
      aria-valuemax={100}
      aria-valuemin={0}
      aria-valuenow={progress}
      className="h-2.5 overflow-hidden rounded-full bg-slate-100"
      role="progressbar"
    >
      <div className="h-full rounded-full bg-leaf transition-[width] motion-reduce:transition-none" style={{ width: `${progress}%` }} />
    </div>
  );
}

function PageHeader({ eyebrow, title, description }: { eyebrow: string; title: string; description: string }) {
  return (
    <header>
      <p className="text-sm font-semibold text-leaf">{eyebrow}</p>
      <h1 className="mt-1 text-3xl font-bold tracking-tight text-ink">{title}</h1>
      <p className="mt-2 text-slate-600">{description}</p>
    </header>
  );
}

function EmptyState({ text }: { text: string }) {
  return <StatusPanel kind="empty" description={text} />;
}

export function ProgressPage() {
  const { data, error, retry } = useEngagementResource<ProgressOverview>("/student/engagement/progress");
  if (!data) return <ResourceState error={error} retry={retry} />;
  const maxDailyXp = Math.max(1, ...data.dailyXp.map((day) => day.xpEarned));

  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Your learning journey" title="Progress" description="See your learning streak, experience, and topic mastery." />
      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <Metric label="Level" value={data.currentLevel.toString()} />
        <Metric label="Experience points" value={data.totalXp.toLocaleString()} />
        <Metric label="Coins" value={data.coins.toLocaleString()} />
        <Metric label="Current streak" value={`${data.currentStreak} days`} />
      </div>
      <section className="rounded-3xl border border-slate-200 bg-white p-5 shadow-sm sm:p-6">
        <div className="mb-3 flex items-center justify-between gap-3">
          <h2 className="font-bold text-ink">Overall progress</h2>
          <span className="font-semibold text-leaf">{data.overallProgressPercent}%</span>
        </div>
        <ProgressBar value={data.overallProgressPercent} />
      </section>
      <section className="rounded-3xl border border-slate-200 bg-white p-5 shadow-sm sm:p-6">
        <h2 className="font-bold text-ink">Experience earned in the last 7 days</h2>
        {data.dailyXp.length ? (
          <div className="mt-5 grid grid-cols-7 items-end gap-2 sm:gap-4">
            {data.dailyXp.map((day) => (
              <div className="flex min-w-0 flex-col items-center gap-2" key={day.date}>
                <span className="text-xs font-medium text-slate-600">{day.xpEarned}</span>
                <div className="flex h-32 w-full items-end rounded-t-xl bg-paper">
                  <div
                    aria-label={`${day.xpEarned} XP`}
                    className="w-full rounded-t-xl bg-leaf"
                    style={{ height: `${Math.max(4, (day.xpEarned / maxDailyXp) * 100)}%` }}
                  />
                </div>
                <span className="text-center text-[10px] text-slate-500 sm:text-xs">
                  {new Date(`${day.date}T00:00:00`).toLocaleDateString(undefined, { weekday: "short" })}
                </span>
              </div>
            ))}
          </div>
        ) : (
          <EmptyState text="Learning activity will appear here as you earn experience." />
        )}
      </section>
      <section className="rounded-3xl border border-slate-200 bg-white p-5 shadow-sm sm:p-6">
        <h2 className="font-bold text-ink">Topic mastery</h2>
        {data.topicMastery.length ? (
          <div className="mt-4 space-y-4">
            {data.topicMastery.map((topic) => (
              <Link className="block rounded-2xl p-2 hover:bg-paper" key={topic.topicId} to={`/topics/${topic.topicId}`}>
                <div className="mb-2 flex items-center justify-between gap-3">
                  <div className="min-w-0">
                    <p className="truncate font-medium text-ink">{topic.topicTitle}</p>
                    <p className="text-xs text-slate-500">{topic.subjectName} · {topic.completedObjectives}/{topic.objectiveCount} objectives</p>
                  </div>
                  <span className="shrink-0 text-sm font-semibold text-leaf">{Math.round(topic.masteryPercent)}%</span>
                </div>
                <ProgressBar value={topic.masteryPercent} />
              </Link>
            ))}
          </div>
        ) : (
          <EmptyState text="Topic mastery will appear when learning content is available." />
        )}
      </section>
      <section className="rounded-3xl border border-slate-200 bg-white p-5 shadow-sm sm:p-6">
        <h2 className="font-bold text-ink">Recent XP activity</h2>
        {data.recentTransactions.length ? (
          <ul className="mt-3 divide-y divide-slate-100">
            {data.recentTransactions.map((transaction) => (
              <li className="flex items-center justify-between gap-4 py-3" key={transaction.id}>
                <div><p className="font-medium text-ink">{transaction.reason}</p><p className="text-xs text-slate-500">{formatDate(transaction.createdAt)}</p></div>
                <span className="font-bold text-leaf">+{transaction.amount} XP</span>
              </li>
            ))}
          </ul>
        ) : (
          <EmptyState text="Your earned experience will appear here." />
        )}
      </section>
    </div>
  );
}

export function AchievementsPage() {
  const { data, error, retry } = useEngagementResource<Achievement[]>("/student/engagement/achievements");
  if (!data) return <ResourceState error={error} retry={retry} />;
  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Milestones" title="Achievements" description="Celebrate the progress and skills you have built." />
      {!data.length ? <EmptyState text="No achievements yet. Complete lessons and quizzes to unlock your first badge." /> : (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {data.map((achievement) => (
            <article className="rounded-3xl border border-amber-100 bg-white p-6 shadow-sm" key={achievement.id}>
              <span aria-hidden="true" className="flex h-12 w-12 items-center justify-center rounded-2xl bg-amber-50 text-2xl">🏅</span>
              <h2 className="mt-4 text-lg font-bold text-ink">{achievement.name}</h2>
              <p className="mt-2 text-sm leading-6 text-slate-600">{achievement.description}</p>
              <p className="mt-4 text-sm font-semibold text-leaf">
                +{achievement.xpReward} XP · +{achievement.coinReward} coins · {formatDate(achievement.earnedAt)}
              </p>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}

export function ChallengesPage() {
  const { data, error, retry } = useEngagementResource<Challenge[]>("/student/engagement/challenges");
  if (!data) return <ResourceState error={error} retry={retry} />;
  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Small goals, big progress" title="Challenges" description="Follow your goals and earn the rewards set for each challenge." />
      {!data.length ? <EmptyState text="You have no challenges yet. Check back when a new one is available." /> : (
        <div className="grid gap-4 md:grid-cols-2">
          {data.map((challenge) => {
            const progress = Math.min(100, Math.round((challenge.currentValue / challenge.targetValue) * 100));
            return (
              <article className="rounded-3xl border border-slate-200 bg-white p-5 shadow-sm" key={challenge.id}>
                <div className="flex items-start justify-between gap-3">
                  <div><p className="text-xs font-semibold uppercase tracking-wide text-leaf">{humanize(challenge.periodType)} · {humanize(challenge.challengeType)}</p><h2 className="mt-1 text-lg font-bold text-ink">{challenge.title}</h2></div>
                  <span className={`rounded-full px-3 py-1 text-xs font-semibold ${challenge.status === "COMPLETED" ? "bg-emerald-50 text-emerald-800" : "bg-paper text-slate-600"}`}>{humanize(challenge.status)}</span>
                </div>
                <p className="mt-2 text-sm leading-6 text-slate-600">{challenge.description || "Complete this learning goal at your own pace."}</p>
                <div className="mb-2 mt-5 flex justify-between text-sm text-slate-600"><span>Progress</span><span>{Math.min(challenge.currentValue, challenge.targetValue)} / {challenge.targetValue}</span></div>
                <ProgressBar value={progress} />
                <p className="mt-4 flex justify-between text-xs text-slate-500">
                  <span>Reward: {challenge.rewardXp} XP · {challenge.rewardCoins} coins</span>
                  <span>Ends {formatDate(challenge.endsAt)}</span>
                </p>
              </article>
            );
          })}
        </div>
      )}
    </div>
  );
}

export function RecommendationsPage() {
  const { data, error, retry } = useEngagementResource<Recommendation[]>("/student/engagement/recommendations");
  if (!data) return <ResourceState error={error} retry={retry} />;
  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Picked for your progress" title="Recommendations" description="Each next step explains how your quiz performance shaped the recommendation." />
      {!data.length ? <EmptyState text="Finish a quiz to receive a recommendation based on your score, accuracy, and topic mastery." /> : (
        <div className="space-y-4">
          {data.map((recommendation) => (
            <article className="rounded-3xl border border-indigo-100 bg-white p-5 shadow-sm sm:p-6" key={recommendation.id}>
              <div className="flex flex-wrap items-center justify-between gap-3">
                <span className="rounded-full bg-indigo-50 px-3 py-1 text-xs font-semibold text-indigo-800">{humanize(recommendation.type)}</span>
                <span className="text-xs text-slate-500">{formatDate(recommendation.createdAt)}</span>
              </div>
              <h2 className="mt-4 text-xl font-bold text-ink">{recommendation.topicTitle || "Learning recommendation"}</h2>
              {recommendation.subjectName && <p className="mt-1 text-sm text-slate-500">{recommendation.subjectName}{recommendation.difficulty ? ` · ${humanize(recommendation.difficulty)}` : ""}</p>}
              <p className="mt-3 leading-7 text-slate-700">{recommendation.rationale}</p>
              <div className="mt-5 flex flex-wrap items-center gap-3">
                {recommendation.topicId && <Link className="button-primary" to={`/topics/${recommendation.topicId}`}>Open recommended topic</Link>}
                <span className="text-xs text-slate-500">Status: {humanize(recommendation.status)}</span>
              </div>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}

export function NotificationsPage() {
  const { data, error, retry } = useEngagementResource<Notification[]>("/student/engagement/notifications");
  const [actionError, setActionError] = useState<string | null>(null);
  const [working, setWorking] = useState(false);

  async function markRead(notificationId: number) {
    const token = getAccessToken();
    if (!token) {
      setActionError("Your session has expired. Please log in again.");
      return;
    }
    setWorking(true);
    setActionError(null);
    try {
      await apiRequest<void>(`/student/engagement/notifications/${notificationId}/read`, {
        method: "PATCH",
        token,
      });
      retry();
    } catch {
      setActionError("We could not update this notification. Please try again.");
    } finally {
      setWorking(false);
    }
  }

  if (!data) return <ResourceState error={error} retry={retry} />;
  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Updates for you" title="Notifications" description="Achievements, streaks, quiz results, and recommended lessons." />
      {actionError && <p className="rounded-2xl bg-rose-50 p-4 text-sm text-rose-800" role="alert">{actionError}</p>}
      {!data.length ? <EmptyState text="You are all caught up. New learning updates will appear here." /> : (
        <div className="space-y-3">
          {data.map((notification) => (
            <article className={`rounded-2xl border p-5 ${notification.readAt ? "border-slate-200 bg-white" : "border-emerald-200 bg-emerald-50/60"}`} key={notification.id}>
              <div className="flex flex-wrap items-start justify-between gap-4">
                <div className="min-w-0">
                  <p className="text-xs font-semibold uppercase tracking-wide text-leaf">{humanize(notification.type)} · {formatDate(notification.createdAt)}</p>
                  <h2 className="mt-1 font-bold text-ink">{notification.title}</h2>
                  <p className="mt-2 text-sm leading-6 text-slate-600">{notification.message}</p>
                </div>
                {!notification.readAt && (
                  <button className="button-secondary shrink-0" disabled={working} onClick={() => void markRead(notification.id)} type="button">
                    Mark as read
                  </button>
                )}
              </div>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}

function Metric({ label, value }: { label: string; value: string }) {
  return <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm"><p className="text-2xl font-bold text-ink">{value}</p><p className="mt-1 text-xs text-slate-500">{label}</p></div>;
}

function humanize(value: string) {
  return value.toLowerCase().replaceAll("_", " ");
}

function formatDate(value: string) {
  return new Date(value).toLocaleDateString(undefined, { month: "short", day: "numeric", year: "numeric" });
}
