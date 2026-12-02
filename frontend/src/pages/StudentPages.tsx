import { useEffect, useState, type ReactNode } from "react";
import { Link, useParams } from "react-router-dom";
import { ApiError, apiRequest, getAccessToken } from "../api/client";
import { StatusPanel } from "../components/StatusPanel";

interface Subject {
  id: number;
  name: string;
  description: string | null;
  totalTopics: number;
  completedTopics: number;
  estimatedLearningTimeMinutes: number;
  progressPercent: number;
}

interface Topic {
  id: number;
  title: string;
  description: string | null;
  difficulty: string;
  estimatedLearningTimeMinutes: number;
  status: string;
  prerequisiteTopicId: number | null;
  prerequisiteTitle: string | null;
  totalObjectives: number;
  completedObjectives: number;
  progressPercent: number;
}

interface Objective {
  id: number;
  code: string;
  description: string;
  difficulty: string;
  prerequisiteObjectiveId: number | null;
  prerequisiteCode: string | null;
  estimatedLearningTimeMinutes: number;
  status: string;
  masteryThreshold: number;
  progressStatus: string;
  masteryScore: number;
}

interface SubjectDetail {
  subject: Subject;
  topics: Topic[];
}

interface TopicDetail {
  topic: Topic;
  objectives: Objective[];
}

interface Dashboard {
  welcomeName: string;
  currentLevel: number;
  xp: number;
  coins: number;
  currentStreak: number;
  overallProgressPercent: number;
  continueLearning: {
    topicId: number;
    topicTitle: string;
    subjectName: string;
    objectiveId: number;
    objectiveDescription: string;
    estimatedLearningTimeMinutes: number;
    masteryScore: number;
  } | null;
  recommendedTopic: {
    topicId: number;
    title: string;
    description: string | null;
    subjectName: string;
    difficulty: string;
    estimatedLearningTimeMinutes: number;
  } | null;
  recentQuizResults: Array<{
    id: number;
    quizTitle: string;
    topicTitle: string;
    scorePercent: number;
    completedAt: string | null;
  }>;
  recentAchievements: Array<{
    id: number;
    name: string;
    description: string;
    xpReward: number;
    earnedAt: string;
  }>;
  dailyChallenge: {
    id: number;
    title: string;
    description: string | null;
    targetValue: number;
    currentValue: number;
    rewardXp: number;
    endsAt: string;
  } | null;
  subjectProgress: Subject[];
  learningStatistics: {
    completedObjectives: number;
    quizzesTaken: number;
    averageQuizScorePercent: number;
    estimatedLearningMinutes: number;
  };
}

function useStudentResource<T>(path: string) {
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
          cause instanceof ApiError
            ? cause.status === 404
              ? "This learning content could not be found."
              : cause.status === 403
                ? "You do not have permission to view this content."
                : "We could not load this content. Please try again."
            : "We could not load this content. Please try again.",
        );
      });

    return () => {
      active = false;
    };
  }, [path, token, attempt]);

  return {
    data,
    error,
    retry: () => setAttempt((value) => value + 1),
  };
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

function ResourceState({
  loading,
  error,
  retry,
}: {
  loading: boolean;
  error: string | null;
  retry: () => void;
}) {
  if (loading) return <StatusPanel kind="loading" />;
  if (error) return <StatusPanel kind="error" description={error} onRetry={retry} />;
  return null;
}

function Card({
  title,
  children,
  action,
}: {
  title: string;
  children: ReactNode;
  action?: ReactNode;
}) {
  return (
    <section className="rounded-3xl border border-slate-200 bg-white p-5 shadow-sm sm:p-6">
      <div className="mb-5 flex items-center justify-between gap-3">
        <h2 className="text-lg font-bold text-ink">{title}</h2>
        {action}
      </div>
      {children}
    </section>
  );
}

export function DashboardPage() {
  const { data, error, retry } = useStudentResource<Dashboard>("/student/dashboard");
  if (!data) return <ResourceState error={error} loading={!error} retry={retry} />;

  const challengeProgress = data.dailyChallenge
    ? Math.round((data.dailyChallenge.currentValue / data.dailyChallenge.targetValue) * 100)
    : 0;

  return (
    <div className="space-y-7">
      <header className="rounded-3xl bg-gradient-to-br from-emerald-800 to-leaf p-6 text-white shadow-sm sm:p-9">
        <p className="text-sm font-semibold text-emerald-100">Your learning garden</p>
        <h1 className="mt-2 text-3xl font-bold tracking-tight sm:text-4xl">
          Welcome back, {data.welcomeName}!
        </h1>
        <p className="mt-2 text-emerald-50">Every step forward is worth celebrating.</p>
        <div className="mt-7 grid grid-cols-2 gap-3 sm:grid-cols-4">
          <Metric label="Current level" value={`${data.currentLevel}`} icon="🌱" />
          <Metric label="Experience points" value={data.xp.toLocaleString()} icon="⭐" />
          <Metric label="Coins" value={data.coins.toLocaleString()} icon="🪙" />
          <Metric label="Current streak" value={`${data.currentStreak} days`} icon="🔥" />
        </div>
      </header>

      <Card title="Overall learning progress">
        <div className="mb-3 flex items-center justify-between">
          <span className="text-sm text-slate-600">Your completed learning objectives</span>
          <strong className="text-leaf">{data.overallProgressPercent}%</strong>
        </div>
        <ProgressBar value={data.overallProgressPercent} />
      </Card>

      <div className="grid gap-5 lg:grid-cols-2">
        <Card title="Continue learning">
          {data.continueLearning ? (
            <div className="rounded-2xl bg-emerald-50 p-5">
              <p className="text-sm font-medium text-leaf">{data.continueLearning.subjectName}</p>
              <h3 className="mt-1 text-xl font-bold text-ink">{data.continueLearning.topicTitle}</h3>
              <p className="mt-2 line-clamp-2 text-sm leading-6 text-slate-600">
                {data.continueLearning.objectiveDescription}
              </p>
              <div className="mt-4 flex items-center justify-between text-xs text-slate-600">
                <span>{data.continueLearning.estimatedLearningTimeMinutes} min</span>
                <span>{Math.round(data.continueLearning.masteryScore)}% mastery</span>
              </div>
              <ProgressBar value={data.continueLearning.masteryScore} />
              <Link className="button-primary mt-5 w-full" to={`/learn/${data.continueLearning.objectiveId}`}>
                Continue lesson
              </Link>
            </div>
          ) : (
            <EmptyMessage text="No lessons in progress yet. Choose a subject and start exploring." />
          )}
        </Card>

        <Card title="Recommended topic">
          {data.recommendedTopic ? (
            <div className="rounded-2xl bg-amber-50 p-5">
              <p className="text-sm font-medium text-amber-800">{data.recommendedTopic.subjectName}</p>
              <h3 className="mt-1 text-xl font-bold text-ink">{data.recommendedTopic.title}</h3>
              <p className="mt-2 text-sm leading-6 text-slate-600">
                {data.recommendedTopic.description || "A new topic is ready for you to explore."}
              </p>
              <p className="mt-4 text-xs text-slate-600">
                {data.recommendedTopic.difficulty.toLowerCase()} ·{" "}
                {data.recommendedTopic.estimatedLearningTimeMinutes} min
              </p>
              <Link className="button-primary mt-5 w-full" to={`/topics/${data.recommendedTopic.topicId}`}>
                Explore topic
              </Link>
            </div>
          ) : (
            <EmptyMessage text="You have explored all available topics. Check back for new lessons." />
          )}
        </Card>

        <Card title="Daily challenge">
          {data.dailyChallenge ? (
            <>
              <div className="flex items-start justify-between gap-3">
                <div>
                  <h3 className="font-semibold text-ink">{data.dailyChallenge.title}</h3>
                  <p className="mt-2 text-sm leading-6 text-slate-600">
                    {data.dailyChallenge.description || "Complete today’s learning goal."}
                  </p>
                </div>
                <span className="shrink-0 rounded-full bg-amber-100 px-3 py-1 text-sm font-bold text-amber-800">
                  +{data.dailyChallenge.rewardXp} XP
                </span>
              </div>
              <div className="mb-2 mt-5 flex justify-between text-sm text-slate-600">
                <span>Challenge progress</span>
                <span>{Math.min(data.dailyChallenge.currentValue, data.dailyChallenge.targetValue)} / {data.dailyChallenge.targetValue}</span>
              </div>
              <ProgressBar value={challengeProgress} />
            </>
          ) : (
            <EmptyMessage text="No active daily challenge right now. Keep learning and check back soon." />
          )}
        </Card>

        <Card title="Subject progress" action={<Link className="text-sm font-semibold text-leaf hover:underline" to="/subjects">All subjects</Link>}>
          {data.subjectProgress.length ? (
            <div className="space-y-5">
              {data.subjectProgress.slice(0, 5).map((subject) => (
                <Link className="block rounded-xl focus:outline-none focus:ring-2 focus:ring-leaf" key={subject.id} to={`/subjects/${subject.id}`}>
                  <div className="mb-2 flex items-center justify-between gap-3 text-sm">
                    <span className="font-medium text-ink">{subject.name}</span>
                    <span className="text-slate-500">{subject.progressPercent}%</span>
                  </div>
                  <ProgressBar value={subject.progressPercent} />
                </Link>
              ))}
            </div>
          ) : (
            <EmptyMessage text="Subjects will appear here when lessons are available." />
          )}
        </Card>

        <Card title="Recent quiz results">
          {data.recentQuizResults.length ? (
            <ul className="divide-y divide-slate-100">
              {data.recentQuizResults.map((result) => (
                <li className="flex items-center justify-between gap-4 py-3 first:pt-0 last:pb-0" key={result.id}>
                  <div className="min-w-0">
                    <p className="truncate font-medium text-ink">{result.quizTitle}</p>
                    <p className="mt-1 text-xs text-slate-500">{result.topicTitle}</p>
                  </div>
                  <span className="shrink-0 rounded-full bg-emerald-50 px-3 py-1 text-sm font-bold text-leaf">
                    {Math.round(result.scorePercent)}%
                  </span>
                </li>
              ))}
            </ul>
          ) : (
            <EmptyMessage text="Your completed quizzes and scores will show here." />
          )}
        </Card>

        <Card title="Recent achievements">
          {data.recentAchievements.length ? (
            <ul className="space-y-3">
              {data.recentAchievements.map((achievement) => (
                <li className="flex gap-3 rounded-xl bg-paper p-3" key={achievement.id}>
                  <span aria-hidden="true" className="text-2xl">🏅</span>
                  <div>
                    <p className="font-semibold text-ink">{achievement.name}</p>
                    <p className="mt-1 text-sm text-slate-600">{achievement.description}</p>
                    <p className="mt-1 text-xs font-medium text-leaf">+{achievement.xpReward} XP</p>
                  </div>
                </li>
              ))}
            </ul>
          ) : (
            <EmptyMessage text="Complete lessons and challenges to earn your first achievement." />
          )}
        </Card>

        <Card title="Learning statistics">
          <div className="grid grid-cols-2 gap-3">
            <Statistic label="Objectives completed" value={data.learningStatistics.completedObjectives} />
            <Statistic label="Quizzes completed" value={data.learningStatistics.quizzesTaken} />
            <Statistic label="Average quiz score" value={`${data.learningStatistics.averageQuizScorePercent}%`} />
            <Statistic label="Learning time" value={`${data.learningStatistics.estimatedLearningMinutes} min`} />
          </div>
        </Card>
      </div>
    </div>
  );
}

export function SubjectsPage() {
  const { data, error, retry } = useStudentResource<Subject[]>("/student/subjects");
  if (!data) return <ResourceState error={error} loading={!error} retry={retry} />;

  return (
    <div className="space-y-6">
      <header>
        <p className="text-sm font-semibold text-leaf">Choose your next step</p>
        <h1 className="mt-1 text-3xl font-bold tracking-tight text-ink">Explore subjects</h1>
        <p className="mt-2 text-slate-600">Browse subjects and keep track of your learning progress.</p>
      </header>
      {!data.length ? (
        <StatusPanel kind="empty" title="No subjects yet" description="New subjects will appear here when they are ready." />
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {data.map((subject) => (
            <Link className="rounded-3xl border border-slate-200 bg-white p-6 shadow-sm hover:shadow-md" key={subject.id} to={`/subjects/${subject.id}`}>
              <span aria-hidden="true" className="flex h-12 w-12 items-center justify-center rounded-2xl bg-emerald-50 text-2xl">📚</span>
              <h2 className="mt-4 text-xl font-bold text-ink">{subject.name}</h2>
              <p className="mt-2 min-h-12 text-sm leading-6 text-slate-600">{subject.description || "Explore lessons and learning objectives in this subject."}</p>
              <div className="mb-2 mt-5 flex justify-between text-xs text-slate-500">
                <span>{subject.completedTopics} of {subject.totalTopics} topics complete</span>
                <span>{subject.progressPercent}%</span>
              </div>
              <ProgressBar value={subject.progressPercent} />
              <p className="mt-3 text-xs text-slate-500">{subject.estimatedLearningTimeMinutes} min estimated learning time</p>
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}

export function SubjectDetailPage() {
  const { id } = useParams();
  const { data, error, retry } = useStudentResource<SubjectDetail>(`/student/subjects/${id}`);
  if (!data) return <ResourceState error={error} loading={!error} retry={retry} />;

  return (
    <div className="space-y-6">
      <Link className="text-sm font-semibold text-leaf hover:underline" to="/subjects">← All subjects</Link>
      <header className="rounded-3xl border border-slate-200 bg-white p-6 shadow-sm sm:p-8">
        <p className="text-sm font-semibold text-leaf">Subject</p>
        <h1 className="mt-1 text-3xl font-bold text-ink">{data.subject.name}</h1>
        <p className="mt-3 max-w-3xl leading-7 text-slate-600">{data.subject.description || "Choose a topic to begin learning."}</p>
        <div className="mb-2 mt-6 flex justify-between text-sm text-slate-600">
          <span>{data.subject.completedTopics} of {data.subject.totalTopics} topics complete</span>
          <span>{data.subject.progressPercent}%</span>
        </div>
        <ProgressBar value={data.subject.progressPercent} />
      </header>
      <h2 className="text-xl font-bold text-ink">Topics</h2>
      {!data.topics.length ? (
        <StatusPanel kind="empty" title="No topics available" description="Topics for this subject will appear here when they are ready." />
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {data.topics.map((topic) => (
            <Link className="rounded-3xl border border-slate-200 bg-white p-5 shadow-sm hover:shadow-md" key={topic.id} to={`/topics/${topic.id}`}>
              <div className="flex items-start justify-between gap-3">
                <h3 className="text-lg font-bold text-ink">{topic.title}</h3>
                <span className="shrink-0 rounded-full bg-paper px-3 py-1 text-xs font-semibold text-leaf">{topic.difficulty.toLowerCase()}</span>
              </div>
              <p className="mt-2 text-sm leading-6 text-slate-600">{topic.description || "A step-by-step learning topic."}</p>
              {topic.prerequisiteTitle && <p className="mt-3 text-xs text-slate-500">Prerequisite: {topic.prerequisiteTitle}</p>}
              <div className="mb-2 mt-4 flex justify-between text-xs text-slate-500">
                <span>{topic.completedObjectives} of {topic.totalObjectives} objectives</span>
                <span>{topic.estimatedLearningTimeMinutes} min</span>
              </div>
              <ProgressBar value={topic.progressPercent} />
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}

export function TopicDetailPage() {
  const { id } = useParams();
  const { data, error, retry } = useStudentResource<TopicDetail>(`/student/topics/${id}`);
  if (!data) return <ResourceState error={error} loading={!error} retry={retry} />;

  return (
    <div className="space-y-6">
      <Link className="text-sm font-semibold text-leaf hover:underline" to="/subjects">← All subjects</Link>
      <header className="rounded-3xl border border-slate-200 bg-white p-6 shadow-sm sm:p-8">
        <div className="flex flex-wrap items-center gap-2">
          <span className="rounded-full bg-emerald-50 px-3 py-1 text-xs font-semibold text-leaf">{data.topic.difficulty.toLowerCase()}</span>
          <span className="text-sm text-slate-500">{data.topic.estimatedLearningTimeMinutes} min estimated</span>
        </div>
        <h1 className="mt-3 text-3xl font-bold text-ink">{data.topic.title}</h1>
        <p className="mt-3 max-w-3xl leading-7 text-slate-600">{data.topic.description || "Work through the objectives below at your own pace."}</p>
        {data.topic.prerequisiteTitle && (
          <p className="mt-4 rounded-xl bg-amber-50 p-3 text-sm text-amber-900">
            Suggested prerequisite: {data.topic.prerequisiteTitle}
          </p>
        )}
        <div className="mb-2 mt-6 flex justify-between text-sm text-slate-600">
          <span>{data.topic.completedObjectives} of {data.topic.totalObjectives} objectives complete</span>
          <span>{data.topic.progressPercent}%</span>
        </div>
        <ProgressBar value={data.topic.progressPercent} />
      </header>
      <section>
        <h2 className="mb-4 text-xl font-bold text-ink">Learning objectives</h2>
        {!data.objectives.length ? (
          <StatusPanel kind="empty" title="No learning objectives yet" description="Objectives for this topic will appear here when they are ready." />
        ) : (
          <ol className="space-y-3">
            {data.objectives.map((objective, index) => (
              <li className="flex gap-4 rounded-2xl border border-slate-200 bg-white p-5" key={objective.id}>
                <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-emerald-50 text-sm font-bold text-leaf">{index + 1}</span>
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <h3 className="font-semibold text-ink">{objective.description}</h3>
                    <span className="rounded-full bg-paper px-2.5 py-1 text-xs text-slate-600">{objective.progressStatus.toLowerCase().replace("_", " ")}</span>
                  </div>
                  {objective.prerequisiteCode && <p className="mt-2 text-xs text-slate-500">Prerequisite: {objective.prerequisiteCode}</p>}
                  <p className="mt-2 text-xs text-slate-500">{objective.difficulty.toLowerCase()} · {objective.estimatedLearningTimeMinutes} min · mastery threshold {Math.round(objective.masteryThreshold)}%</p>
                  <Link className="mt-3 inline-flex text-sm font-semibold text-leaf hover:underline" to={`/learn/${objective.id}`}>
                    Start learning
                  </Link>
                </div>
              </li>
            ))}
          </ol>
        )}
      </section>
    </div>
  );
}

function Metric({ label, value, icon }: { label: string; value: string; icon: string }) {
  return (
    <div className="rounded-2xl bg-white/10 p-4 backdrop-blur-sm">
      <span aria-hidden="true" className="text-xl">{icon}</span>
      <p className="mt-2 text-xl font-bold">{value}</p>
      <p className="mt-1 text-xs text-emerald-100">{label}</p>
    </div>
  );
}

function Statistic({ label, value }: { label: string; value: number | string }) {
  return (
    <div className="rounded-2xl bg-paper p-4">
      <p className="text-2xl font-bold text-ink">{value}</p>
      <p className="mt-1 text-xs text-slate-600">{label}</p>
    </div>
  );
}

function EmptyMessage({ text }: { text: string }) {
  return <p className="rounded-2xl bg-paper p-4 text-sm leading-6 text-slate-600">{text}</p>;
}
