import { useCallback, useEffect, useMemo, useState, type FormEvent, type ReactNode } from "react";
import { Link } from "react-router-dom";
import { ApiError, apiDownload, apiRequest, getAccessToken } from "../api/client";
import { StatusPanel } from "../components/StatusPanel";
import { invalidateApprovedContentCache } from "../learningContentCache";

type AdminRow = Record<string, unknown> & { id: number };
type FieldType = "text" | "textarea" | "number" | "select" | "checkbox" | "json" | "lines" | "datetime-local";

interface OptionSource {
  path: string;
  label: (row: AdminRow) => string;
}

interface EditorField {
  name: string;
  label: string;
  type?: FieldType;
  required?: boolean;
  nullable?: boolean;
  options?: Array<{ value: string; label: string }>;
  optionSource?: OptionSource;
  help?: string;
}

interface AdminResourceConfig {
  title: string;
  path: string;
  fields: EditorField[];
  columns: Array<{ key: string; label: string }>;
  createOnly?: boolean;
}

interface AdminOverview {
  learners: number;
  subjects: number;
  topics: number;
  objectives: number;
  quizzes: number;
  pendingAiDrafts: number;
  activeChallenges: number;
  activeLearners7Days: number;
  systemStatus: string;
}

interface Analytics {
  learners: number;
  activeLearners7Days: number;
  overallCompletionPercent: number;
  averageQuizAccuracy: number;
  topicMastery: Array<{
    topicId: number;
    topicTitle: string;
    subjectName: string;
    learnerCount: number;
    averageMastery: number;
    completedObjectives: number;
  }>;
  quizAccuracy: Array<{
    quizId: number;
    quizTitle: string;
    topicTitle: string;
    attemptCount: number;
    averageAccuracy: number;
  }>;
  engagement: Array<{ date: string; activeLearners: number }>;
}

const enumOptions = (values: string[]) => values.map((value) => ({ value, label: value.replaceAll("_", " ") }));

const subjectConfig: AdminResourceConfig = {
  title: "Subjects",
  path: "/admin/subjects",
  columns: [{ key: "name", label: "Subject" }, { key: "description", label: "Description" }],
  fields: [
    { name: "name", label: "Subject name", required: true },
    { name: "description", label: "Description", type: "textarea" },
  ],
};

const topicConfig: AdminResourceConfig = {
  title: "Topics",
  path: "/admin/topics",
  columns: [
    { key: "title", label: "Topic" }, { key: "subjectName", label: "Subject" },
    { key: "difficulty", label: "Difficulty" }, { key: "estimatedLearningTimeMinutes", label: "Minutes" },
    { key: "status", label: "Status" },
  ],
  fields: [
    { name: "subjectId", label: "Subject", type: "select", required: true,
      optionSource: { path: "/admin/subjects", label: (row) => String(row.name) } },
    { name: "title", label: "Topic title", required: true },
    { name: "description", label: "Description", type: "textarea" },
    { name: "sortOrder", label: "Sort order", type: "number", required: true },
    { name: "difficulty", label: "Difficulty", type: "select", required: true,
      options: enumOptions(["BEGINNER", "INTERMEDIATE", "ADVANCED"]) },
    { name: "prerequisiteTopicId", label: "Prerequisite topic", type: "select", nullable: true,
      optionSource: { path: "/admin/topics", label: (row) => `${String(row.title)} · #${String(row.id)}` } },
    { name: "estimatedLearningTimeMinutes", label: "Estimated minutes", type: "number", required: true },
    { name: "status", label: "Status", type: "select", required: true,
      options: enumOptions(["DRAFT", "PUBLISHED", "ARCHIVED"]) },
  ],
};

const objectiveConfig: AdminResourceConfig = {
  title: "Learning objectives",
  path: "/admin/objectives",
  columns: [
    { key: "code", label: "Code" }, { key: "topicTitle", label: "Topic" },
    { key: "difficulty", label: "Difficulty" }, { key: "status", label: "Status" },
  ],
  fields: [
    { name: "topicId", label: "Topic", type: "select", required: true,
      optionSource: { path: "/admin/topics", label: (row) => `${String(row.title)} · #${String(row.id)}` } },
    { name: "code", label: "Objective code", required: true },
    { name: "description", label: "Approved learning objective", type: "textarea", required: true },
    { name: "difficulty", label: "Difficulty", type: "select", required: true,
      options: enumOptions(["BEGINNER", "INTERMEDIATE", "ADVANCED"]) },
    { name: "prerequisiteObjectiveId", label: "Prerequisite objective", type: "select", nullable: true,
      optionSource: { path: "/admin/objectives", label: (row) => `${String(row.code)} · #${String(row.id)}` } },
    { name: "estimatedLearningTimeMinutes", label: "Estimated minutes", type: "number", required: true },
    { name: "status", label: "Status", type: "select", required: true,
      options: enumOptions(["DRAFT", "PUBLISHED", "ARCHIVED"]) },
    { name: "masteryThreshold", label: "Mastery threshold (%)", type: "number", required: true },
  ],
};

const contentConfig: AdminResourceConfig = {
  title: "Learning content",
  path: "/admin/content",
  columns: [
    { key: "title", label: "Title" }, { key: "objectiveCode", label: "Objective" },
    { key: "contentType", label: "Type" }, { key: "aiReviewStatus", label: "AI review" },
  ],
  fields: [
    { name: "objectiveId", label: "Learning objective", type: "select", required: true,
      optionSource: { path: "/admin/objectives", label: (row) => `${String(row.code)} · #${String(row.id)}` } },
    { name: "title", label: "Content title", required: true },
    { name: "contentType", label: "Content type", type: "select", required: true,
      options: enumOptions(["EXPLANATION", "EXAMPLE", "KEY_CONCEPTS", "IMPORTANT_POINTS", "SUMMARY", "REVISION", "PRACTICE"]) },
    { name: "body", label: "Content", type: "textarea" },
    { name: "mediaUrl", label: "Image/reference URL", help: "Use an HTTPS URL or a local path." },
    { name: "interactiveData", label: "Interactive practice JSON", type: "json", help: "Optional JSON object or array." },
    { name: "sortOrder", label: "Section order", type: "number", required: true },
  ],
};

const quizConfig: AdminResourceConfig = {
  title: "Quizzes",
  path: "/admin/quizzes",
  columns: [
    { key: "title", label: "Quiz" }, { key: "topicTitle", label: "Topic" },
    { key: "questionCount", label: "Questions" }, { key: "passingScore", label: "Passing %" },
    { key: "timeLimitSeconds", label: "Seconds" }, { key: "published", label: "Published" },
  ],
  fields: [
    { name: "topicId", label: "Topic", type: "select", required: true,
      optionSource: { path: "/admin/topics", label: (row) => `${String(row.title)} · #${String(row.id)}` } },
    { name: "title", label: "Quiz title", required: true },
    { name: "description", label: "Description", type: "textarea" },
    { name: "passingScore", label: "Passing score (%)", type: "number", required: true },
    { name: "timeLimitSeconds", label: "Time limit (seconds)", type: "number", required: true },
    { name: "published", label: "Published to students", type: "checkbox" },
  ],
};

const questionConfig: AdminResourceConfig = {
  title: "Quiz questions",
  path: "/admin/questions",
  columns: [
    { key: "quizTitle", label: "Quiz" }, { key: "questionType", label: "Type" },
    { key: "prompt", label: "Question" }, { key: "points", label: "Points" },
  ],
  fields: [
    { name: "quizId", label: "Quiz", type: "select", required: true,
      optionSource: { path: "/admin/quizzes", label: (row) => `${String(row.title)} · #${String(row.id)}` } },
    { name: "questionType", label: "Question type", type: "select", required: true,
      options: enumOptions(["MULTIPLE_CHOICE", "TRUE_FALSE", "SHORT_ANSWER"]) },
    { name: "prompt", label: "Question", type: "textarea", required: true },
    { name: "options", label: "Options (one per line)", type: "lines", help: "Leave empty for short-answer questions." },
    { name: "correctAnswers", label: "Correct answers (one per line)", type: "lines", required: true },
    { name: "explanation", label: "Answer explanation", type: "textarea" },
    { name: "category", label: "Question category", required: true },
    { name: "points", label: "Points", type: "number", required: true },
    { name: "sortOrder", label: "Question order", type: "number", required: true },
  ],
};

const badgeConfig: AdminResourceConfig = {
  title: "Badges",
  path: "/admin/badges",
  columns: [
    { key: "name", label: "Badge" }, { key: "description", label: "Description" },
    { key: "xpReward", label: "XP" }, { key: "coinReward", label: "Coins" },
  ],
  fields: [
    { name: "name", label: "Badge name", required: true },
    { name: "description", label: "Description", type: "textarea", required: true },
    { name: "iconUrl", label: "Icon URL" },
    { name: "xpReward", label: "XP reward", type: "number", required: true },
    { name: "coinReward", label: "Coin reward", type: "number", required: true },
    { name: "criteria", label: "Unlock criteria JSON", type: "json" },
  ],
};

const challengeConfig: AdminResourceConfig = {
  title: "Challenges",
  path: "/admin/challenges",
  columns: [
    { key: "title", label: "Challenge" }, { key: "displayName", label: "Learner" },
    { key: "periodType", label: "Period" }, { key: "status", label: "Status" },
    { key: "rewardXp", label: "XP" }, { key: "rewardCoins", label: "Coins" },
  ],
  fields: [
    { name: "studentId", label: "Assign to learner", type: "select", required: true,
      optionSource: { path: "/admin/learners", label: (row) => `${String(row.displayName ?? row.username)} · #${String(row.id)}` } },
    { name: "title", label: "Challenge title", required: true },
    { name: "description", label: "Description", type: "textarea" },
    { name: "challengeType", label: "Goal", type: "select", required: true,
      options: enumOptions(["LESSONS_COMPLETED", "QUIZZES_COMPLETED", "PERFECT_QUIZZES", "DAILY_LOGINS"]) },
    { name: "targetValue", label: "Target count", type: "number", required: true },
    { name: "rewardXp", label: "XP reward", type: "number", required: true },
    { name: "rewardCoins", label: "Coin reward", type: "number", required: true },
    { name: "periodType", label: "Period", type: "select", required: true,
      options: enumOptions(["DAILY", "WEEKLY", "MONTHLY", "ONE_TIME"]) },
    { name: "startsAt", label: "Starts at", type: "datetime-local", required: true },
    { name: "endsAt", label: "Ends at", type: "datetime-local", required: true },
  ],
};

export function AdminOverviewPage() {
  const { data, error, loading, retry } = useResource<AdminOverview>("/admin/overview");
  if (loading) return <StatusPanel kind="loading" />;
  if (error || !data) return <StatusPanel kind="error" description={error ?? "Overview unavailable."} onRetry={retry} />;

  const metrics = [
    ["Learners", data.learners], ["Active this week", data.activeLearners7Days],
    ["Subjects", data.subjects], ["Topics", data.topics], ["Objectives", data.objectives],
    ["Quizzes", data.quizzes], ["Pending AI drafts", data.pendingAiDrafts],
    ["Active challenges", data.activeChallenges],
  ];
  return (
    <div className="space-y-7">
      <header className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="text-sm font-semibold text-leaf">Platform administration</p>
          <h1 className="mt-1 text-3xl font-bold text-ink">Admin overview</h1>
        </div>
        <span className={`rounded-full px-3 py-1 text-sm font-semibold ${data.systemStatus === "ONLINE" ? "bg-emerald-100 text-emerald-800" : "bg-red-100 text-red-800"}`}>
          System {data.systemStatus.toLowerCase()}
        </span>
      </header>
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        {metrics.map(([label, value]) => (
          <div className="rounded-2xl border border-slate-200 bg-white p-5" key={label}>
            <p className="text-sm text-slate-600">{label}</p>
            <p className="mt-2 text-3xl font-bold text-ink">{value}</p>
          </div>
        ))}
      </div>
      <section className="rounded-3xl border border-slate-200 bg-white p-6">
        <h2 className="text-lg font-bold text-ink">Admin tasks</h2>
        <div className="mt-4 flex flex-wrap gap-3">
          <Link className="button-primary" to="/admin/ai-content">
            Review AI drafts ({data.pendingAiDrafts})
          </Link>
          <Link className="button-secondary" to="/admin/analytics">View learner analytics</Link>
          <Link className="button-secondary" to="/admin/content/create">Create learning content</Link>
        </div>
      </section>
    </div>
  );
}

export function AdminSubjectsPage() {
  return <ResourceEditor config={subjectConfig} />;
}
export function AdminTopicsPage() {
  return <ResourceEditor config={topicConfig} />;
}
export function AdminObjectivesPage() {
  return <ResourceEditor config={objectiveConfig} />;
}
export function AdminContentPage() {
  return (
    <div className="space-y-8">
      <ResourceEditor config={contentConfig} />
      <ReferenceManager />
    </div>
  );
}
export function AdminCreateContentPage() {
  return <ResourceEditor config={{ ...contentConfig, title: "Create learning content", createOnly: true }} />;
}
export function AdminQuizzesPage() {
  return <ResourceEditor config={quizConfig} />;
}
export function AdminQuestionsPage() {
  return <ResourceEditor config={questionConfig} />;
}
export function AdminBadgesPage() {
  return <ResourceEditor config={badgeConfig} />;
}
export function AdminChallengesPage() {
  return <ResourceEditor config={challengeConfig} />;
}

export function AdminAnalyticsPage() {
  const { data, error, loading, retry } = useResource<Analytics>("/admin/analytics");
  if (loading) return <StatusPanel kind="loading" />;
  if (error || !data) return <StatusPanel kind="error" description={error ?? "Analytics unavailable."} onRetry={retry} />;

  return (
    <div className="space-y-7">
      <header>
        <p className="text-sm font-semibold text-leaf">Platform and learner metrics</p>
        <h1 className="mt-1 text-3xl font-bold text-ink">Learning analytics</h1>
      </header>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <MetricCard title="Learners" value={data.learners} />
        <MetricCard title="Active in 7 days" value={data.activeLearners7Days} />
        <MetricCard title="Overall completion" value={`${Math.round(data.overallCompletionPercent)}%`} />
        <MetricCard title="Average quiz accuracy" value={`${Math.round(data.averageQuizAccuracy)}%`} />
      </div>
      <div className="grid gap-5 lg:grid-cols-2">
        <section className="rounded-3xl border border-slate-200 bg-white p-6">
          <h2 className="mb-5 text-lg font-bold text-ink">Topic mastery</h2>
          {data.topicMastery.length === 0 ? <EmptyMessage /> : (
            <div className="space-y-4">
              {data.topicMastery.map((topic) => (
                <div key={topic.topicId}>
                  <div className="mb-1 flex justify-between gap-3 text-sm">
                    <span className="font-medium text-ink">{topic.subjectName}: {topic.topicTitle}</span>
                    <span className="text-slate-600">{Math.round(topic.averageMastery)}%</span>
                  </div>
                  <div className="h-2 overflow-hidden rounded-full bg-slate-100">
                    <div className="h-full rounded-full bg-leaf" style={{ width: `${clamp(topic.averageMastery)}%` }} />
                  </div>
                  <p className="mt-1 text-xs text-slate-500">{topic.completedObjectives} completions · {topic.learnerCount} progress records</p>
                </div>
              ))}
            </div>
          )}
        </section>
        <section className="rounded-3xl border border-slate-200 bg-white p-6">
          <h2 className="mb-5 text-lg font-bold text-ink">Active engagement by day</h2>
          {data.engagement.length === 0 ? <EmptyMessage /> : (
            <div className="space-y-3">
              {data.engagement.slice().reverse().map((day) => {
                const max = Math.max(1, ...data.engagement.map((item) => item.activeLearners));
                return (
                  <div className="grid grid-cols-[6rem_1fr_2rem] items-center gap-3" key={day.date}>
                    <span className="text-xs text-slate-600">{day.date}</span>
                    <div className="h-2 overflow-hidden rounded-full bg-slate-100">
                      <div className="h-full rounded-full bg-amber-500" style={{ width: `${(day.activeLearners / max) * 100}%` }} />
                    </div>
                    <span className="text-right text-xs font-semibold">{day.activeLearners}</span>
                  </div>
                );
              })}
            </div>
          )}
        </section>
      </div>
      <section className="overflow-hidden rounded-3xl border border-slate-200 bg-white">
        <div className="p-6"><h2 className="text-lg font-bold text-ink">Quiz accuracy</h2></div>
        {data.quizAccuracy.length === 0 ? <div className="px-6 pb-6"><EmptyMessage /></div> : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[36rem] text-left text-sm">
              <thead className="bg-slate-50 text-slate-600"><tr>
                <th className="px-6 py-3">Quiz</th><th className="px-6 py-3">Topic</th>
                <th className="px-6 py-3">Attempts</th><th className="px-6 py-3">Average accuracy</th>
              </tr></thead>
              <tbody className="divide-y divide-slate-100">
                {data.quizAccuracy.map((quiz) => <tr key={quiz.quizId}>
                  <td className="px-6 py-3 font-medium text-ink">{quiz.quizTitle}</td>
                  <td className="px-6 py-3">{quiz.topicTitle}</td>
                  <td className="px-6 py-3">{quiz.attemptCount}</td>
                  <td className="px-6 py-3">{Math.round(quiz.averageAccuracy)}%</td>
                </tr>)}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}

function ResourceEditor({ config }: { config: AdminResourceConfig }) {
  const { data, error, loading, retry, setData } = useResource<AdminRow[]>(config.path);
  const [related, setRelated] = useState<Record<string, AdminRow[]>>({});
  const [relatedError, setRelatedError] = useState<string | null>(null);
  const [form, setForm] = useState<Record<string, string>>({});
  const [editing, setEditing] = useState<AdminRow | null>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const token = getAccessToken();
  const sources = useMemo(() => [...new Set(config.fields.flatMap((field) => field.optionSource?.path ?? []))], [config]);

  const refresh = useCallback(async () => {
    if (!token) return;
    try {
      setData(await apiRequest<AdminRow[]>(config.path, { token }));
    } catch (cause) {
      setFormError(messageFor(cause));
    }
  }, [config.path, setData, token]);

  useEffect(() => {
    let active = true;
    if (!token || sources.length === 0) return () => { active = false; };
    void Promise.all(sources.map(async (path) => [path, await apiRequest<AdminRow[]>(path, { token })] as const))
      .then((entries) => {
        if (active) setRelated(Object.fromEntries(entries));
      })
      .catch((cause: unknown) => {
        if (active) setRelatedError(messageFor(cause));
      });
    return () => { active = false; };
  }, [sources, token]);

  function resetForm() {
    setEditing(null);
    setForm({});
    setFormError(null);
    setMessage(null);
  }

  function editRow(row: AdminRow) {
    setEditing(row);
    setMessage(null);
    setFormError(null);
    setForm(Object.fromEntries(config.fields.map((field) => [field.name, formValue(field, row[field.name])])));
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!token) {
      setFormError("Your admin session has expired. Sign in again.");
      return;
    }
    let payload: Record<string, unknown>;
    try {
      payload = Object.fromEntries(config.fields.map((field) => [field.name, parseField(field, form[field.name] ?? "")]));
    } catch (cause) {
      setFormError(cause instanceof Error ? cause.message : "Check the form values.");
      return;
    }
    setBusy(true);
    setFormError(null);
    setMessage(null);
    try {
      await apiRequest(config.path + (editing ? `/${editing.id}` : ""), {
        method: editing ? "PUT" : "POST",
        token,
        body: payload,
      });
      if (config.path === "/admin/content") invalidateApprovedContentCache();
      setMessage(editing ? "Changes saved." : "Record created.");
      resetForm();
      await refresh();
    } catch (cause) {
      setFormError(messageFor(cause));
    } finally {
      setBusy(false);
    }
  }

  async function deleteRow(row: AdminRow) {
    if (!token || !window.confirm(`Delete record #${row.id}?`)) return;
    setBusy(true);
    setFormError(null);
    setMessage(null);
    try {
      await apiRequest<void>(`${config.path}/${row.id}`, { method: "DELETE", token });
      if (config.path === "/admin/content") invalidateApprovedContentCache();
      if (editing?.id === row.id) resetForm();
      setMessage("Record deleted.");
      await refresh();
    } catch (cause) {
      setFormError(messageFor(cause));
    } finally {
      setBusy(false);
    }
  }

  if (loading) return <StatusPanel kind="loading" />;
  if (error || !data) return <StatusPanel kind="error" description={error ?? "Records unavailable."} onRetry={retry} />;

  return (
    <div className="space-y-6">
      <header>
        <p className="text-sm font-semibold text-leaf">Admin console</p>
        <h1 className="mt-1 text-3xl font-bold text-ink">{config.title}</h1>
      </header>
      <div className={`grid gap-6 ${config.createOnly ? "max-w-3xl" : "xl:grid-cols-[minmax(19rem,0.8fr)_minmax(0,1.2fr)]"}`}>
        <form className="space-y-4 rounded-3xl border border-slate-200 bg-white p-6" onSubmit={(event) => void submit(event)}>
          <div className="flex items-start justify-between gap-3">
            <div>
              <h2 className="text-lg font-bold text-ink">{editing ? "Edit record" : "Add a record"}</h2>
              {editing && <p className="mt-1 text-sm text-slate-500">Record #{editing.id}</p>}
            </div>
            {editing && <button className="text-sm font-semibold text-leaf hover:underline" onClick={resetForm} type="button">Cancel edit</button>}
          </div>
          {config.fields.map((field) => (
            <EditorControl
              field={field}
              key={field.name}
              options={field.optionSource ? related[field.optionSource.path] ?? [] : []}
              value={form[field.name] ?? ""}
              onChange={(value) => setForm((current) => ({ ...current, [field.name]: value }))}
            />
          ))}
          {relatedError && <p className="text-sm text-red-700" role="alert">Related records could not be loaded: {relatedError}</p>}
          {formError && <p className="text-sm text-red-700" role="alert">{formError}</p>}
          {message && <p className="text-sm text-emerald-800" role="status">{message}</p>}
          <button className="button-primary" disabled={busy} type="submit">
            {busy ? "Saving…" : editing ? "Save changes" : "Create"}
          </button>
        </form>

        {!config.createOnly && (
          <section className="overflow-hidden rounded-3xl border border-slate-200 bg-white">
            <div className="flex items-center justify-between p-5">
              <h2 className="text-lg font-bold text-ink">Saved records</h2>
              <button className="text-sm font-semibold text-leaf hover:underline" onClick={() => void refresh()} type="button">Refresh</button>
            </div>
            {data.length === 0 ? <div className="px-5 pb-5"><EmptyMessage /></div> : (
              <div className="overflow-x-auto">
                <table className="w-full min-w-[36rem] text-left text-sm">
                  <thead className="bg-slate-50 text-slate-600"><tr>
                    {config.columns.map((column) => <th className="px-4 py-3" key={column.key}>{column.label}</th>)}
                    <th className="px-4 py-3">Actions</th>
                  </tr></thead>
                  <tbody className="divide-y divide-slate-100">
                    {data.map((row) => <tr key={row.id}>
                      {config.columns.map((column) => <td className="max-w-64 px-4 py-3 align-top" key={column.key}>
                        <span className="line-clamp-3 break-words">{displayValue(row[column.key])}</span>
                      </td>)}
                      <td className="whitespace-nowrap px-4 py-3">
                        <button className="mr-3 font-semibold text-leaf hover:underline" onClick={() => editRow(row)} type="button">Edit</button>
                        <button className="font-semibold text-red-700 hover:underline" disabled={busy} onClick={() => void deleteRow(row)} type="button">Delete</button>
                      </td>
                    </tr>)}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        )}
      </div>
    </div>
  );
}

function EditorControl({
  field, value, options, onChange,
}: {
  field: EditorField;
  value: string;
  options: AdminRow[];
  onChange: (value: string) => void;
}) {
  const baseClass = "field-control mt-1";
  const type = field.type ?? "text";
  const label = <span className="mb-1 block text-sm font-medium text-slate-700">{field.label}</span>;
  let control: ReactNode;
  if (type === "textarea" || type === "json" || type === "lines") {
    control = <textarea
      className={`${baseClass} min-h-24`}
      onChange={(event) => onChange(event.target.value)}
      required={field.required}
      value={value}
    />;
  } else if (type === "select") {
    const choices = field.options ?? options.map((row) => ({
      value: String(row.id),
      label: field.optionSource?.label(row) ?? String(row.id),
    }));
    control = <select className={baseClass} onChange={(event) => onChange(event.target.value)} required={field.required} value={value}>
      <option value="">{field.nullable ? "None" : "Choose…"}</option>
      {choices.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
    </select>;
  } else if (type === "checkbox") {
    control = <input checked={value === "true"} className="h-5 w-5 accent-emerald-700" onChange={(event) => onChange(String(event.target.checked))} type="checkbox" />;
  } else {
    control = <input
      className={baseClass}
      max={type === "number" && field.name.toLowerCase().includes("score") ? 100 : undefined}
      min={type === "number" ? field.name.toLowerCase().includes("score") ? 0 : field.name === "sortOrder" ? 0 : 1 : undefined}
      onChange={(event) => onChange(event.target.value)}
      required={field.required}
      step={type === "number" ? "any" : undefined}
      type={type}
      value={value}
    />;
  }
  return <label className="block">{label}{control}{field.help && <span className="mt-1 block text-xs text-slate-500">{field.help}</span>}</label>;
}

function ReferenceManager() {
  const { data, error, loading, retry } = useResource<AdminRow[]>("/admin/content");
  const [contentId, setContentId] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [fileActionBusy, setFileActionBusy] = useState(false);
  const token = getAccessToken();
  const selected = data?.find((row) => String(row.id) === contentId);
  if (loading) return <StatusPanel kind="loading" />;
  if (error || !data) return <StatusPanel kind="error" description={error ?? "References unavailable."} onRetry={retry} />;

  async function upload(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!token || !selected || !file) return;
    const body = new FormData();
    body.append("file", file);
    setBusy(true);
    setNotice(null);
    setFailure(null);
    try {
      await apiRequest(`/admin/content/${selected.id}/references`, { method: "POST", token, body });
      setFile(null);
      setNotice("Reference file attached.");
      await retry();
    } catch (cause) {
      setFailure(messageFor(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="space-y-4 rounded-3xl border border-slate-200 bg-white p-6">
      <div>
        <h2 className="text-xl font-bold text-ink">Reference files</h2>
        <p className="mt-1 text-sm text-slate-600">Attach a PDF, text, Markdown, PNG, JPEG, or WebP reference up to 5 MB.</p>
      </div>
      <form className="grid gap-3 md:grid-cols-[1fr_1fr_auto]" onSubmit={(event) => void upload(event)}>
        <select className="field-control" onChange={(event) => setContentId(event.target.value)} required value={contentId}>
          <option value="">Choose learning content…</option>
          {data.map((row) => <option key={row.id} value={row.id}>{String(row.title)} · #{row.id}</option>)}
        </select>
        <input accept=".pdf,.txt,.md,.png,.jpg,.jpeg,.webp" className="field-control" onChange={(event) => setFile(event.target.files?.[0] ?? null)} required type="file" />
        <button className="button-primary" disabled={busy || !file || !selected} type="submit">{busy ? "Uploading…" : "Attach file"}</button>
      </form>
      {failure && <p className="text-sm text-red-700" role="alert">{failure}</p>}
      {notice && <p className="text-sm text-emerald-800" role="status">{notice}</p>}
      {selected && Array.isArray(selected.references) && selected.references.length > 0 && (
        <ul className="divide-y divide-slate-100 rounded-xl border border-slate-100">
          {(selected.references as Array<Record<string, unknown>>).map((reference) => (
            <li className="flex flex-wrap items-center justify-between gap-3 p-3" key={String(reference.id)}>
              <span className="text-sm text-ink">{String(reference.fileName)} <span className="text-slate-500">({String(reference.contentType)})</span></span>
              <div className="flex gap-3">
                <button className="text-sm font-semibold text-leaf hover:underline" disabled={fileActionBusy} onClick={() => void downloadReference(selected.id, reference.id, token, setFailure, setFileActionBusy)} type="button">Download</button>
                <button className="text-sm font-semibold text-red-700 hover:underline" disabled={fileActionBusy} onClick={() => void removeReference(selected.id, reference.id, token, retry, setFailure, setFileActionBusy)} type="button">Remove</button>
              </div>
            </li>
          ))}
        </ul>
      )}
      {failure && <p className="text-sm text-red-700" role="alert">{failure}</p>}
    </section>
  );
}

async function downloadReference(
  contentId: unknown, referenceId: unknown, token: string | null,
  setFailure: (message: string | null) => void, setBusy: (busy: boolean) => void,
) {
  if (!token) return;
  setBusy(true);
  setFailure(null);
  try {
    const { blob, fileName } = await apiDownload(
      `/admin/content/${String(contentId)}/references/${String(referenceId)}`, token);
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = fileName ?? "reference";
    anchor.click();
    URL.revokeObjectURL(url);
  } catch (cause) {
    setFailure(messageFor(cause));
  } finally {
    setBusy(false);
  }
}

async function removeReference(
  contentId: unknown, referenceId: unknown, token: string | null, refresh: () => void,
  setFailure: (message: string | null) => void, setBusy: (busy: boolean) => void,
) {
  if (!token || !window.confirm("Remove this reference file?")) return;
  setBusy(true);
  setFailure(null);
  try {
    await apiRequest<void>(`/admin/content/${String(contentId)}/references/${String(referenceId)}`, { method: "DELETE", token });
    refresh();
  } catch (cause) {
    setFailure(messageFor(cause));
  } finally {
    setBusy(false);
  }
}

function MetricCard({ title, value }: { title: string; value: string | number }) {
  return <div className="rounded-2xl border border-slate-200 bg-white p-5">
    <p className="text-sm text-slate-600">{title}</p><p className="mt-2 text-2xl font-bold text-ink">{value}</p>
  </div>;
}

function EmptyMessage() {
  return <p className="rounded-2xl bg-slate-50 p-4 text-sm text-slate-600">No records yet. They will appear here when available.</p>;
}

function useResource<T>(path: string) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [attempt, setAttempt] = useState(0);
  const token = getAccessToken();
  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    if (!token) {
      setError("Your administrator session has expired. Sign in again.");
      setLoading(false);
      return () => { active = false; };
    }
    void apiRequest<T>(path, { token })
      .then((result) => { if (active) setData(result); })
      .catch((cause) => { if (active) setError(messageFor(cause)); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [path, token, attempt]);
  return { data, error, loading, retry: () => setAttempt((value) => value + 1), setData };
}

function messageFor(cause: unknown) {
  return cause instanceof ApiError ? cause.message : "The request could not be completed. Check your connection and try again.";
}

function parseField(field: EditorField, value: string): unknown {
  if (value === "" && field.nullable) return null;
  switch (field.type) {
    case "number":
      return value === "" && field.nullable ? null : Number(value);
    case "checkbox":
      return value === "true";
    case "lines":
      return value.split(/\r?\n/).map((line) => line.trim()).filter(Boolean);
    case "json":
      if (!value.trim()) return null;
      try {
        return JSON.parse(value) as unknown;
      } catch {
        throw new Error(`${field.label} must be valid JSON.`);
      }
    case "datetime-local": {
      const date = new Date(value);
      if (Number.isNaN(date.getTime())) throw new Error(`${field.label} is required.`);
      return date.toISOString();
    }
    case "select":
      return value === "" ? null : Number.isNaN(Number(value)) ? value : Number(value);
    default:
      return value === "" && field.nullable ? null : value;
  }
}

function formValue(field: EditorField, value: unknown): string {
  if (value === null || value === undefined) return "";
  if (field.type === "checkbox") return String(Boolean(value));
  if (field.type === "json") return JSON.stringify(value, null, 2);
  if (field.type === "lines") return Array.isArray(value) ? value.join("\n") : "";
  if (field.type === "datetime-local") {
    const date = new Date(String(value));
    const localDate = new Date(date.getTime() - date.getTimezoneOffset() * 60000);
    return Number.isNaN(localDate.getTime()) ? "" : localDate.toISOString().slice(0, 16);
  }
  return String(value);
}

function displayValue(value: unknown): string {
  if (value === null || value === undefined || value === "") return "—";
  if (typeof value === "boolean") return value ? "Yes" : "No";
  if (typeof value === "object") return JSON.stringify(value);
  return String(value);
}

function clamp(value: number) {
  return Math.max(0, Math.min(100, value));
}
