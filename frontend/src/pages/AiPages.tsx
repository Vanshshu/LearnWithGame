import { useEffect, useState, type FormEvent } from "react";
import { useSearchParams } from "react-router-dom";
import { ApiError, apiRequest, getAccessToken } from "../api/client";
import { invalidateApprovedContentCache } from "../learningContentCache";
import { StatusPanel } from "../components/StatusPanel";

type TutorAction =
  | "EXPLANATION"
  | "EXAMPLES"
  | "HINT"
  | "INCORRECT_ANSWER_BREAKDOWN"
  | "EXTRA_PRACTICE"
  | "SUMMARY"
  | "REVISION"
  | "RECOMMENDATION";

interface SubjectRow {
  id: number;
  name: string;
}

interface TopicRow {
  id: number;
  title: string;
}

interface ObjectiveRow {
  id: number;
  code: string;
  description: string;
}

interface SubjectDetail {
  topics: TopicRow[];
}

interface TopicDetail {
  topic: TopicRow;
  objectives: ObjectiveRow[];
}

interface TutorReply {
  subjectName: string;
  topicId: number;
  topicTitle: string;
  difficulty: string;
  objectiveId: number;
  objectiveCode: string;
  action: string;
  content: {
    text?: string;
    examples?: string[];
    summary?: string;
    revisionPoints?: string[];
    recommendation?: string;
    rationale?: string;
  };
  available: boolean;
  fallbackMessage: string | null;
}

interface Review {
  id: number;
  objectiveId: number;
  contentKind: "LESSON" | "QUIZ";
  title: string;
  status: string;
  reviewNote: string | null;
  createdAt: string;
  objectiveCode: string;
  objectiveDescription: string;
  subjectName: string;
  topicTitle: string;
  difficulty: string;
  content: {
    sections?: Array<{ id: number; contentType: string; title: string; body: string }>;
    questions?: Array<{
      id: number;
      questionType: string;
      prompt: string;
      options: string[] | null;
      correctAnswers: string[];
      explanation: string | null;
      category: string;
      points: number;
    }>;
  };
}

interface GenerationResponse {
  reviewId: number | null;
  contentKind: string;
  status: string;
  available: boolean;
  content: unknown;
  fallbackMessage: string | null;
}

export function AiTutorPage() {
  const [searchParams] = useSearchParams();
  const initialObjectiveId = toPositiveInteger(searchParams.get("objectiveId"));
  const initialTopicId = toPositiveInteger(searchParams.get("topicId"));
  const attemptFromUrl = toPositiveInteger(searchParams.get("attemptId"));
  const questionFromUrl = toPositiveInteger(searchParams.get("questionId"));
  const [subjects, setSubjects] = useState<SubjectRow[]>([]);
  const [topics, setTopics] = useState<TopicRow[]>([]);
  const [objectives, setObjectives] = useState<ObjectiveRow[]>([]);
  const [subjectId, setSubjectId] = useState("");
  const [topicId, setTopicId] = useState(initialTopicId?.toString() ?? "");
  const [objectiveId, setObjectiveId] = useState(initialObjectiveId?.toString() ?? "");
  const [action, setAction] = useState<TutorAction>(
    attemptFromUrl && questionFromUrl ? "INCORRECT_ANSWER_BREAKDOWN" : "EXPLANATION",
  );
  const [question, setQuestion] = useState("");
  const [attemptId, setAttemptId] = useState(attemptFromUrl?.toString() ?? "");
  const [questionId, setQuestionId] = useState(questionFromUrl?.toString() ?? "");
  const [reply, setReply] = useState<TutorReply | null>(null);
  const [loadingSubjects, setLoadingSubjects] = useState(true);
  const [loadingOptions, setLoadingOptions] = useState(false);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    const token = getAccessToken();
    if (!token) {
      setError("Your session has expired. Please log in again.");
      setLoadingSubjects(false);
      return () => {
        active = false;
      };
    }
    void apiRequest<SubjectRow[]>("/student/subjects", { token })
      .then((result) => {
        if (active) setSubjects(result);
      })
      .catch(() => {
        if (active) setError("We could not load your subjects. Please try again.");
      })
      .finally(() => {
        if (active) setLoadingSubjects(false);
      });
    return () => {
      active = false;
    };
  }, []);

  async function chooseSubject(value: string) {
    setSubjectId(value);
    setTopicId("");
    setObjectiveId("");
    setTopics([]);
    setObjectives([]);
    setReply(null);
    if (!value) return;
    const token = getAccessToken();
    if (!token) return setError("Your session has expired. Please log in again.");
    setLoadingOptions(true);
    setError(null);
    try {
      const result = await apiRequest<SubjectDetail>(`/student/subjects/${value}`, { token });
      setTopics(result.topics);
    } catch {
      setError("We could not load topics for this subject. Please try again.");
    } finally {
      setLoadingOptions(false);
    }
  }

  async function chooseTopic(value: string) {
    setTopicId(value);
    setObjectiveId("");
    setObjectives([]);
    setReply(null);
    if (!value) return;
    const token = getAccessToken();
    if (!token) return setError("Your session has expired. Please log in again.");
    setLoadingOptions(true);
    setError(null);
    try {
      const result = await apiRequest<TopicDetail>(`/student/topics/${value}`, { token });
      setObjectives(result.objectives);
    } catch {
      setError("We could not load objectives for this topic. Please try again.");
    } finally {
      setLoadingOptions(false);
    }
  }

  async function askTutor(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const token = getAccessToken();
    const numericObjectiveId = toPositiveInteger(objectiveId);
    if (!token) {
      setError("Your session has expired. Please log in again.");
      return;
    }
    if (!numericObjectiveId) {
      setError("Choose a published learning objective before asking the tutor.");
      return;
    }
    setSending(true);
    setError(null);
    setReply(null);
    try {
      const result = await apiRequest<TutorReply>("/student/ai-tutor/ask", {
        method: "POST",
        token,
        body: {
          objectiveId: numericObjectiveId,
          topicId: toPositiveInteger(topicId),
          action,
          question,
          quizAttemptId: action === "INCORRECT_ANSWER_BREAKDOWN" ? toPositiveInteger(attemptId) : null,
          questionId: action === "INCORRECT_ANSWER_BREAKDOWN" ? toPositiveInteger(questionId) : null,
        },
      });
      setReply(result);
    } catch (cause) {
      setError(
        cause instanceof ApiError && cause.status === 404
          ? "This objective or submitted answer is not available in the selected topic."
          : "The tutor could not answer right now. Please check your selection and try again.",
      );
    } finally {
      setSending(false);
    }
  }

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <header className="rounded-3xl bg-gradient-to-br from-emerald-800 to-leaf p-6 text-white shadow-sm sm:p-8">
        <p className="text-sm font-semibold text-emerald-100">Learning support</p>
        <h1 className="mt-1 text-3xl font-bold">AI Tutor</h1>
        <p className="mt-2 max-w-2xl leading-7 text-emerald-50">
          Get help with one approved learning objective. The tutor stays within the selected topic and difficulty.
        </p>
      </header>
      {loadingSubjects ? <StatusPanel kind="loading" /> : null}
      {error && <p className="rounded-2xl bg-rose-50 p-4 text-sm text-rose-800" role="alert">{error}</p>}
      {!loadingSubjects && !subjects.length && !initialObjectiveId ? (
        <StatusPanel kind="empty" title="No subjects available" description="Published subjects will appear here when they are ready." />
      ) : (
        <form className="space-y-5 rounded-3xl border border-slate-200 bg-white p-5 shadow-sm sm:p-7" onSubmit={(event) => void askTutor(event)}>
          <div className="grid gap-4 sm:grid-cols-2">
            <label className="block text-sm font-medium text-slate-700">
              Subject
              <select className="mt-2 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-ink focus:outline-none focus:ring-2 focus:ring-leaf" onChange={(event) => void chooseSubject(event.target.value)} value={subjectId}>
                <option value="">Choose a subject</option>
                {subjects.map((subject) => <option key={subject.id} value={subject.id}>{subject.name}</option>)}
              </select>
            </label>
            <label className="block text-sm font-medium text-slate-700">
              Topic
              <select className="mt-2 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-ink focus:outline-none focus:ring-2 focus:ring-leaf" disabled={!topics.length || loadingOptions} onChange={(event) => void chooseTopic(event.target.value)} value={topicId}>
                <option value="">Choose a topic</option>
                {topics.map((topic) => <option key={topic.id} value={topic.id}>{topic.title}</option>)}
              </select>
            </label>
          </div>
          <label className="block text-sm font-medium text-slate-700">
            Approved learning objective
            {objectives.length ? (
              <select className="mt-2 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-ink focus:outline-none focus:ring-2 focus:ring-leaf" onChange={(event) => setObjectiveId(event.target.value)} value={objectiveId}>
                <option value="">Choose an objective</option>
                {objectives.map((objective) => <option key={objective.id} value={objective.id}>{objective.code} — {objective.description}</option>)}
              </select>
            ) : (
              <input
                className="mt-2 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-ink focus:outline-none focus:ring-2 focus:ring-leaf"
                min={1}
                onChange={(event) => setObjectiveId(event.target.value)}
                placeholder="Select a topic or enter the objective ID from a lesson"
                type="number"
                value={objectiveId}
              />
            )}
          </label>
          <div className="grid gap-4 sm:grid-cols-2">
            <label className="block text-sm font-medium text-slate-700">
              How can the tutor help?
              <select className="mt-2 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-ink focus:outline-none focus:ring-2 focus:ring-leaf" onChange={(event) => setAction(event.target.value as TutorAction)} value={action}>
                <option value="EXPLANATION">Simple explanation</option>
                <option value="EXAMPLES">Examples</option>
                <option value="HINT">Hint</option>
                <option value="INCORRECT_ANSWER_BREAKDOWN">Explain an incorrect quiz answer</option>
                <option value="EXTRA_PRACTICE">Extra practice</option>
                <option value="SUMMARY">Topic summary</option>
                <option value="REVISION">Revision help</option>
                <option value="RECOMMENDATION">Recommended next action</option>
              </select>
            </label>
            {action === "INCORRECT_ANSWER_BREAKDOWN" && (
              <div className="grid grid-cols-2 gap-3">
                <label className="block text-sm font-medium text-slate-700">Attempt ID<input className="mt-2 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-ink focus:outline-none focus:ring-2 focus:ring-leaf" min={1} onChange={(event) => setAttemptId(event.target.value)} type="number" value={attemptId} /></label>
                <label className="block text-sm font-medium text-slate-700">Question ID<input className="mt-2 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-ink focus:outline-none focus:ring-2 focus:ring-leaf" min={1} onChange={(event) => setQuestionId(event.target.value)} type="number" value={questionId} /></label>
              </div>
            )}
          </div>
          <label className="block text-sm font-medium text-slate-700">
            Your question (optional)
            <textarea className="mt-2 min-h-28 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-ink focus:outline-none focus:ring-2 focus:ring-leaf" maxLength={1000} onChange={(event) => setQuestion(event.target.value)} placeholder="Tell the tutor what you would like help understanding." value={question} />
          </label>
          <button className="button-primary" disabled={sending || loadingOptions || !objectiveId} type="submit">
            {sending ? "Thinking…" : "Ask the tutor"}
          </button>
        </form>
      )}
      {reply && (
        <section className="space-y-4 rounded-3xl border border-emerald-100 bg-white p-5 shadow-sm sm:p-7" aria-live="polite">
          <div>
            <p className="text-sm font-semibold text-leaf">{reply.subjectName} · {reply.topicTitle} · {reply.difficulty.toLowerCase()}</p>
            <h2 className="mt-1 text-xl font-bold text-ink">{actionLabel(reply.action)}</h2>
          </div>
          {!reply.available && <p className="rounded-xl bg-amber-50 p-3 text-sm text-amber-900">{reply.fallbackMessage}</p>}
          <TutorContent content={reply.content} />
        </section>
      )}
    </div>
  );
}

export function AdminAiContentPage() {
  const [objectiveId, setObjectiveId] = useState("");
  const [reviews, setReviews] = useState<Review[] | null>(null);
  const [loading, setLoading] = useState(true);
  const [working, setWorking] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [note, setNote] = useState("");
  const [generation, setGeneration] = useState<GenerationResponse | null>(null);

  async function loadReviews() {
    const token = getAccessToken();
    if (!token) {
      setError("Your session has expired. Please log in again.");
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      setReviews(await apiRequest<Review[]>("/admin/ai-content/reviews?status=PENDING", { token }));
    } catch {
      setError("We could not load AI content awaiting review.");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadReviews();
  }, []);

  async function generate(kind: "lessons" | "quizzes") {
    const token = getAccessToken();
    const selectedObjective = toPositiveInteger(objectiveId);
    if (!token || !selectedObjective) {
      setError(token ? "Enter a valid published objective ID." : "Your session has expired. Please log in again.");
      return;
    }
    setWorking(true);
    setError(null);
    setGeneration(null);
    try {
      const result = await apiRequest<GenerationResponse>(`/admin/ai-content/${kind}`, {
        method: "POST",
        token,
        body: { objectiveId: selectedObjective },
      });
      setGeneration(result);
      await loadReviews();
    } catch {
      setError("Content generation failed. Confirm the objective is published, then try again.");
    } finally {
      setWorking(false);
    }
  }

  async function decide(reviewId: number, decision: "approve" | "reject") {
    const token = getAccessToken();
    if (!token) {
      setError("Your session has expired. Please log in again.");
      return;
    }
    setWorking(true);
    setError(null);
    try {
      await apiRequest<void>(`/admin/ai-content/reviews/${reviewId}/${decision}`, {
        method: "POST",
        token,
        ...(decision === "reject" ? { body: { note } } : {}),
      });
      invalidateApprovedContentCache();
      await loadReviews();
    } catch {
      setError(`We could not ${decision} this item. It may already have been reviewed.`);
    } finally {
      setWorking(false);
    }
  }

  return (
    <div className="space-y-7">
      <header>
        <p className="text-sm font-semibold text-leaf">Admin content tools</p>
        <h1 className="mt-1 text-3xl font-bold tracking-tight text-ink">AI Content Review</h1>
        <p className="mt-2 text-slate-600">Generate content for a published objective. Nothing reaches students until an admin approves it.</p>
      </header>
      {error && <p className="rounded-2xl bg-rose-50 p-4 text-sm text-rose-800" role="alert">{error}</p>}
      <section className="rounded-3xl border border-slate-200 bg-white p-5 shadow-sm sm:p-6">
        <h2 className="text-lg font-bold text-ink">Generate scoped content</h2>
        <div className="mt-4 flex flex-wrap items-end gap-3">
          <label className="min-w-48 flex-1 text-sm font-medium text-slate-700">
            Published objective ID
            <input className="mt-2 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-ink focus:outline-none focus:ring-2 focus:ring-leaf" min={1} onChange={(event) => setObjectiveId(event.target.value)} type="number" value={objectiveId} />
          </label>
          <button className="button-primary" disabled={working || !objectiveId} onClick={() => void generate("lessons")} type="button">Generate lesson</button>
          <button className="button-secondary" disabled={working || !objectiveId} onClick={() => void generate("quizzes")} type="button">Generate quiz</button>
        </div>
        {generation && (
          <div className={`mt-4 rounded-2xl p-4 ${generation.available ? "bg-emerald-50" : "bg-amber-50"}`} role="status">
            <p className="font-semibold text-ink">{generation.status}: {generation.contentKind.toLowerCase()}</p>
            {generation.fallbackMessage && <p className="mt-1 text-sm text-amber-900">{generation.fallbackMessage}</p>}
            <p className="mt-1 text-sm text-slate-600">
              {generation.reviewId ? `Review #${generation.reviewId} is waiting for approval.` : "Fallback content was returned but not saved."}
            </p>
          </div>
        )}
      </section>
      <section className="space-y-4">
        <div className="flex items-center justify-between gap-3">
          <h2 className="text-xl font-bold text-ink">Pending review</h2>
          <button className="button-secondary" disabled={loading || working} onClick={() => void loadReviews()} type="button">Refresh</button>
        </div>
        {loading ? <StatusPanel kind="loading" /> : error && !reviews ? null : !reviews?.length ? (
          <StatusPanel kind="empty" title="Nothing to review" description="New generated lessons and quizzes will be listed here." />
        ) : reviews.map((review) => (
          <article className="rounded-3xl border border-slate-200 bg-white p-5 shadow-sm sm:p-6" key={review.id}>
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <p className="text-xs font-semibold uppercase tracking-wide text-leaf">{review.contentKind.toLowerCase()} · {review.subjectName} / {review.topicTitle} · {review.difficulty.toLowerCase()}</p>
                <h3 className="mt-1 text-lg font-bold text-ink">{review.title}</h3>
                <p className="mt-1 text-sm text-slate-500">{review.objectiveCode}: {review.objectiveDescription}</p>
              </div>
              <span className="rounded-full bg-amber-50 px-3 py-1 text-xs font-semibold text-amber-900">Pending</span>
            </div>
            {review.content.sections?.map((section) => (
              <div className="mt-4 rounded-xl bg-paper p-4" key={section.id}>
                <p className="text-xs font-semibold uppercase text-leaf">{section.contentType.replaceAll("_", " ")}</p>
                <h4 className="mt-1 font-semibold text-ink">{section.title}</h4>
                <p className="mt-2 whitespace-pre-wrap text-sm leading-6 text-slate-700">{section.body}</p>
              </div>
            ))}
            {review.content.questions?.map((question, index) => (
              <div className="mt-4 rounded-xl bg-paper p-4" key={question.id}>
                <h4 className="font-semibold text-ink">{index + 1}. {question.prompt}</h4>
                {question.options && <p className="mt-2 text-sm text-slate-600">Options: {question.options.join(" · ")}</p>}
                <p className="mt-1 text-sm text-emerald-800">Answer: {question.correctAnswers.join(" / ")}</p>
                {question.explanation && <p className="mt-1 text-sm text-slate-600">{question.explanation}</p>}
              </div>
            ))}
            <label className="mt-4 block text-sm font-medium text-slate-700">
              Rejection note (optional)
              <input className="mt-2 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-ink focus:outline-none focus:ring-2 focus:ring-leaf" maxLength={1000} onChange={(event) => setNote(event.target.value)} value={note} />
            </label>
            <div className="mt-4 flex gap-3">
              <button className="button-primary" disabled={working} onClick={() => void decide(review.id, "approve")} type="button">Approve and publish</button>
              <button className="button-secondary" disabled={working} onClick={() => void decide(review.id, "reject")} type="button">Reject</button>
            </div>
          </article>
        ))}
      </section>
    </div>
  );
}

function TutorContent({ content }: { content: TutorReply["content"] }) {
  if (content.text) return <p className="whitespace-pre-wrap leading-7 text-slate-700">{content.text}</p>;
  if (content.examples) {
    return <ul className="list-inside list-disc space-y-2 text-slate-700">{content.examples.map((example, index) => <li key={`${index}-${example}`}>{example}</li>)}</ul>;
  }
  return (
    <div className="space-y-3">
      {content.summary && <p className="leading-7 text-slate-700">{content.summary}</p>}
      {content.revisionPoints && <ul className="list-inside list-disc space-y-2 text-slate-700">{content.revisionPoints.map((point, index) => <li key={`${index}-${point}`}>{point}</li>)}</ul>}
      {content.recommendation && <p className="font-semibold text-ink">{content.recommendation}</p>}
      {content.rationale && <p className="text-sm leading-6 text-slate-600">{content.rationale}</p>}
    </div>
  );
}

function toPositiveInteger(value: string | null) {
  if (!value || !/^[1-9]\d*$/.test(value)) return null;
  const parsed = Number(value);
  return Number.isSafeInteger(parsed) ? parsed : null;
}

function actionLabel(action: string) {
  return action.toLowerCase().replaceAll("_", " ");
}
