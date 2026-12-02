import { useCallback, useEffect, useRef, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { ApiError, apiDownload, apiRequest, getAccessToken } from "../api/client";
import { StatusPanel } from "../components/StatusPanel";
import { useAuth } from "../auth/AuthContext";
import { readApprovedContentCache, writeApprovedContentCache } from "../learningContentCache";

interface LearningContent {
  learningObjectiveId: number;
  objectiveDescription: string;
  topicId: number;
  topicTitle: string;
  subjectName: string;
  completed: boolean;
  sections: ContentSection[];
  previousObjectiveId: number | null;
  nextObjectiveId: number | null;
  practiceQuizId: number | null;
}

interface ContentSection {
  id: number;
  contentType: string;
  title: string;
  body: string | null;
  mediaUrl: string | null;
  interactiveData: {
    question?: string;
    options?: string[];
    correctAnswer?: string;
    feedback?: string;
  } | null;
  references: Array<{ id: number; fileName: string; contentType: string }>;
}

interface QuizQuestion {
  id: number;
  prompt: string;
  questionType: string;
  options: unknown;
  points: number;
}

interface QuizDetails {
  id: number;
  title: string;
  description: string | null;
  passingScore: number;
  timeLimitSeconds: number;
  questions: QuizQuestion[];
}

interface QuizAttempt {
  attemptId: number;
  quizId: number;
  startedAt: string;
  timeLimitSeconds: number;
}

interface QuizResult {
  attemptId: number;
  quizId: number;
  quizTitle: string;
  scorePercent: number;
  earnedPoints: number;
  totalPoints: number;
  accuracyPercent: number;
  passed: boolean;
  timeTakenSeconds: number;
  timeLimitSeconds: number;
  timeExpired: boolean;
  topicPerformance: {
    topicId: number;
    objectiveId: number | null;
    topicTitle: string;
    previousAttempts: number;
    previousAverageScorePercent: number;
  };
  recommendedNextAction: {
    action: string;
    message: string;
    path: string;
  };
  questions: Array<{
    questionId: number;
    prompt: string;
    questionType: string;
    submittedAnswer: string | null;
    correct: boolean;
    correctAnswers: string[];
    explanation: string | null;
    earnedPoints: number;
    totalPoints: number;
  }>;
}

function useResource<T>(path: string) {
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
          cause instanceof ApiError && cause.status === 404
            ? "This learning activity could not be found."
            : "We could not load this activity. Please try again.",
        );
      });

    return () => {
      active = false;
    };
  }, [path, token, attempt]);

  return { data, error, retry: () => setAttempt((value) => value + 1), setData };
}

function LoadingOrError({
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

function useLearningContent(path: string, userId: number | undefined) {
  const [data, setData] = useState<LearningContent | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [fromCache, setFromCache] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const token = getAccessToken();
  const objectiveId = path.match(/\/learning-objectives\/(\d+)\/content/)?.[1] ?? "";

  useEffect(() => {
    let active = true;
    const cached = userId && objectiveId ? readApprovedContentCache<LearningContent>(userId, objectiveId) : null;
    setData(cached);
    setFromCache(Boolean(cached));
    setError(null);
    setLoading(!cached);
    if (!token) {
      if (!cached) setError("Your session has expired. Please log in again.");
      setLoading(false);
      return () => { active = false; };
    }

    void apiRequest<LearningContent>(path, { token })
      .then((result) => {
        if (!active) return;
        setData(result);
        setFromCache(false);
        if (userId && objectiveId && result.sections.length > 0) {
          writeApprovedContentCache(userId, objectiveId, result);
        }
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cached) {
          setFromCache(true);
          return;
        }
        setError(
          cause instanceof ApiError && cause.status === 404
            ? "This learning content could not be found."
            : "We could not load this content. Please try again.",
        );
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => { active = false; };
  }, [path, token, userId, objectiveId, attempt]);

  return {
    data,
    error,
    loading,
    fromCache,
    retry: () => setAttempt((value) => value + 1),
    setData,
  };
}

export function LearningPage() {
  const { id } = useParams();
  const { user } = useAuth();
  const { data, error, retry, setData, fromCache } = useLearningContent(
    `/student/learning-objectives/${id ?? ""}/content`,
    user?.id,
  );
  const [completed, setCompleted] = useState(false);
  const [marking, setMarking] = useState(false);
  const [markError, setMarkError] = useState<string | null>(null);

  useEffect(() => {
    setCompleted(data?.completed ?? false);
  }, [data]);

  async function markComplete() {
    if (!data || marking) return;
    const token = getAccessToken();
    if (!token) {
      setMarkError("Your session has expired. Please log in again.");
      return;
    }
    setMarking(true);
    setMarkError(null);
    try {
      await apiRequest(`/student/learning-objectives/${data.learningObjectiveId}/complete`, {
        method: "POST",
        token,
      });
      setCompleted(true);
      const updated = { ...data, completed: true };
      setData(updated);
      if (user) writeApprovedContentCache(user.id, String(data.learningObjectiveId), updated);
    } catch {
      setMarkError("We could not save your progress. Please try again.");
    } finally {
      setMarking(false);
    }
  }

  if (!data) return <LoadingOrError error={error} loading={!error} retry={retry} />;

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <Link className="text-sm font-semibold text-leaf hover:underline" to={`/topics/${data.topicId}`}>
        ← {data.topicTitle}
      </Link>
      {fromCache && (
        <p className="rounded-xl bg-amber-50 px-4 py-3 text-sm text-amber-900" role="status">
          Showing a saved lesson copy for a slower or unavailable connection.
        </p>
      )}
      <header className="rounded-3xl bg-gradient-to-br from-emerald-800 to-leaf p-6 text-white shadow-sm sm:p-8">
        <p className="text-sm font-semibold text-emerald-100">{data.subjectName} · {data.topicTitle}</p>
        <h1 className="mt-2 text-3xl font-bold">{data.objectiveDescription}</h1>
        <p className="mt-3 text-sm text-emerald-50">
          Take your time with each section. You can return to this lesson whenever you need a review.
        </p>
      </header>

      {!data.sections.length ? (
        <StatusPanel
          kind="empty"
          title="Lesson material is not available yet"
          description="The learning objective is ready, but its lesson sections have not been added."
        />
      ) : (
        <div className="space-y-4">
          {data.sections.map((section, index) => (
            <ContentBlock index={index} key={section.id} section={section} />
          ))}
        </div>
      )}

      {markError && <p className="rounded-xl bg-red-50 p-3 text-sm text-red-700" role="alert">{markError}</p>}
      <div className="grid gap-3 sm:grid-cols-2">
        <Link
          aria-disabled={!data.previousObjectiveId}
          className={`button-secondary ${!data.previousObjectiveId ? "pointer-events-none opacity-50" : ""}`}
          to={data.previousObjectiveId ? `/learn/${data.previousObjectiveId}` : "#"}
        >
          ← Previous
        </Link>
        <Link
          aria-disabled={!data.nextObjectiveId}
          className={`button-secondary ${!data.nextObjectiveId ? "pointer-events-none opacity-50" : ""}`}
          to={data.nextObjectiveId ? `/learn/${data.nextObjectiveId}` : "#"}
        >
          Next →
        </Link>
        <button className="button-primary" disabled={marking || completed || !data.sections.length} onClick={() => void markComplete()} type="button">
          {completed ? "Lesson complete ✓" : marking ? "Saving progress…" : "Mark as Complete"}
        </button>
        <Link className="button-secondary" to={`/ai-tutor?objectiveId=${data.learningObjectiveId}&topicId=${data.topicId}`}>
          Ask AI Tutor
        </Link>
        {data.practiceQuizId ? (
          <Link className="button-primary sm:col-span-2" to={`/quiz/${data.practiceQuizId}`}>
            Practice Topic
          </Link>
        ) : (
          <Link className="button-secondary sm:col-span-2" to={`/topics/${data.topicId}`}>
            Back to topic
          </Link>
        )}
      </div>
    </div>
  );
}

function ContentBlock({ section, index }: { section: ContentSection; index: number }) {
  const [downloadError, setDownloadError] = useState<string | null>(null);
  const [downloading, setDownloading] = useState<number | null>(null);
  const type = section.contentType.toUpperCase().replaceAll("-", "_");
  const isImage = type === "IMAGE" || Boolean(section.mediaUrl);
  const isKeyList = type === "KEY_CONCEPTS" || type === "IMPORTANT_POINTS" || type === "REVISION";
  const isCallout = type === "SUMMARY" || type === "REVISION";
  const items = section.body?.split(/\r?\n/).map((item) => item.trim()).filter(Boolean) ?? [];

  return (
    <section className={`rounded-3xl border p-5 shadow-sm sm:p-7 ${isCallout ? "border-amber-200 bg-amber-50" : "border-slate-200 bg-white"}`}>
      <p className="text-xs font-bold uppercase tracking-wider text-leaf">Section {index + 1} · {type.replaceAll("_", " ").toLowerCase()}</p>
      <h2 className="mt-2 text-xl font-bold text-ink">{section.title}</h2>
      {isImage && section.mediaUrl && (
        <figure className="mt-4">
          <img alt={section.title} className="max-h-96 w-full rounded-2xl object-contain" loading="lazy" src={section.mediaUrl} />
          {section.body && <figcaption className="mt-2 text-sm text-slate-600">{section.body}</figcaption>}
        </figure>
      )}
      {!isImage && isKeyList && items.length > 1 ? (
        <ul className="mt-4 list-disc space-y-2 pl-5 text-base leading-7 text-slate-700">
          {items.map((item, itemIndex) => <li key={`${section.id}-${itemIndex}`}>{item.replace(/^[-•*]\s*/, "")}</li>)}
        </ul>
      ) : !isImage && section.body ? (
        <p className="mt-4 whitespace-pre-line text-base leading-8 text-slate-700">{section.body}</p>
      ) : null}
      {section.references.length > 0 && (
        <div className="mt-5 border-t border-slate-100 pt-4">
          <h3 className="text-sm font-semibold text-ink">Reference materials</h3>
          <ul className="mt-2 space-y-2">
            {section.references.map((reference) => (
              <li key={reference.id}>
                <button
                  className="text-left text-sm font-medium text-leaf underline disabled:opacity-60"
                  disabled={downloading !== null}
                  onClick={() => void downloadLearningReference(reference.id, setDownloading, setDownloadError)}
                  type="button"
                >
                  {downloading === reference.id ? "Downloading…" : `Download ${reference.fileName}`}
                </button>
                <span className="ml-2 text-xs text-slate-500">{reference.contentType}</span>
              </li>
            ))}
          </ul>
          {downloadError && <p className="mt-2 text-sm text-red-700" role="alert">{downloadError}</p>}
        </div>
      )}
      {type === "INTERACTIVE_PRACTICE" && section.interactiveData && (
        <PracticeCheck data={section.interactiveData} />
      )}
    </section>
  );
}

async function downloadLearningReference(
  referenceId: number,
  setDownloading: (id: number | null) => void,
  setError: (message: string | null) => void,
) {
  const token = getAccessToken();
  if (!token) {
    setError("Your session has expired. Please sign in again.");
    return;
  }
  setDownloading(referenceId);
  setError(null);
  try {
    const { blob, fileName } = await apiDownload(`/student/learning-content-references/${referenceId}`, token);
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = fileName ?? "reference";
    anchor.click();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  } catch {
    setError("This reference could not be downloaded. Check your connection and try again.");
  } finally {
    setDownloading(null);
  }
}

function PracticeCheck({
  data,
}: {
  data: NonNullable<ContentSection["interactiveData"]>;
}) {
  const [answer, setAnswer] = useState<string | null>(null);
  const [checked, setChecked] = useState(false);
  const options = data.options ?? [];
  return (
    <div className="mt-5 rounded-2xl bg-emerald-50 p-4">
      <h3 className="font-semibold text-ink">{data.question ?? "Quick practice check"}</h3>
      <div className="mt-3 grid gap-2 sm:grid-cols-2">
        {options.map((option) => (
          <button
            aria-pressed={answer === option}
            className={`rounded-xl border px-4 py-3 text-left text-sm ${answer === option ? "border-leaf bg-white font-semibold text-leaf" : "border-emerald-100 bg-white text-slate-700"}`}
            key={option}
            onClick={() => {
              setAnswer(option);
              setChecked(false);
            }}
            type="button"
          >
            {option}
          </button>
        ))}
      </div>
      <button className="button-primary mt-3 min-h-10 px-4 py-2 text-sm" disabled={!answer} onClick={() => setChecked(true)} type="button">
        Check answer
      </button>
      {checked && (
        <p className="mt-3 text-sm font-medium text-ink" role="status">
          {answer?.trim().toLowerCase() === data.correctAnswer?.trim().toLowerCase()
            ? data.feedback ?? "That’s right. Well done!"
            : "Not quite. Review this section and try again."}
        </p>
      )}
    </div>
  );
}

export function QuizPage() {
  const { id } = useParams();
  const { data: quiz, error, retry } = useResource<QuizDetails>(`/student/quizzes/${id ?? ""}`);
  const [attempt, setAttempt] = useState<QuizAttempt | null>(null);
  const [startError, setStartError] = useState<string | null>(null);
  const [remainingSeconds, setRemainingSeconds] = useState<number | null>(null);
  const [answers, setAnswers] = useState<Record<number, string>>({});
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const navigate = useNavigate();
  const submittingRef = useRef(false);
  const autoSubmitTriggered = useRef(false);
  const answersRef = useRef<Record<number, string>>({});

  useEffect(() => {
    if (!quiz || !quiz.questions.length) return;
    let active = true;
    const token = getAccessToken();
    if (!token) {
      setStartError("Your session has expired. Please log in again.");
      return () => {
        active = false;
      };
    }
    void apiRequest<QuizAttempt>(`/student/quizzes/${quiz.id}/attempts`, { method: "POST", token })
      .then((result) => {
        if (!active) return;
        setAttempt(result);
        setRemainingSeconds(result.timeLimitSeconds);
      })
      .catch(() => {
        if (active) setStartError("We could not start this quiz. Please try again.");
      });
    return () => {
      active = false;
    };
  }, [quiz]);

  const submitQuiz = useCallback(async () => {
    if (!attempt || submittingRef.current) return;
    const token = getAccessToken();
    if (!token) {
      setSubmitError("Your session has expired. Please log in again.");
      return;
    }
    submittingRef.current = true;
    setIsSubmitting(true);
    setSubmitError(null);
    try {
      const result = await apiRequest<QuizResult>(`/student/quiz-attempts/${attempt.attemptId}/submit`, {
        method: "POST",
        token,
        body: {
          answers: Object.entries(answersRef.current).map(([questionId, answer]) => ({
            questionId: Number(questionId),
            answer,
          })),
        },
      });
      navigate(`/quiz/${result.attemptId}/result`, { replace: true });
    } catch {
      submittingRef.current = false;
      setIsSubmitting(false);
      setSubmitError("We could not submit your answers. Please retry your submission.");
    }
  }, [attempt, navigate]);

  useEffect(() => {
    if (!attempt || remainingSeconds === null || isSubmitting) return;
    if (remainingSeconds <= 0) {
      if (!autoSubmitTriggered.current) {
        autoSubmitTriggered.current = true;
        void submitQuiz();
      }
      return;
    }
    const timer = window.setTimeout(() => setRemainingSeconds((value) => value === null ? null : value - 1), 1000);
    return () => window.clearTimeout(timer);
  }, [attempt, remainingSeconds, isSubmitting, submitQuiz]);

  if (!quiz) return <LoadingOrError error={error} loading={!error} retry={retry} />;
  if (!quiz.questions.length) {
    return <StatusPanel kind="empty" title="No questions are available" description="This quiz does not have any published questions yet." />;
  }
  if (startError) return <StatusPanel kind="error" description={startError} onRetry={() => window.location.reload()} />;
  if (!attempt) return <StatusPanel kind="loading" title="Starting your quiz…" />;

  function updateAnswer(questionId: number, answer: string) {
    setAnswers((current) => {
      const updated = { ...current, [questionId]: answer };
      answersRef.current = updated;
      return updated;
    });
  }

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <header className="rounded-3xl bg-gradient-to-br from-indigo-800 to-indigo-600 p-6 text-white shadow-sm sm:p-8">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div>
            <p className="text-sm font-semibold text-indigo-100">Practice quiz</p>
            <h1 className="mt-1 text-3xl font-bold">{quiz.title}</h1>
            {quiz.description && <p className="mt-2 text-indigo-100">{quiz.description}</p>}
          </div>
          <div aria-live="polite" className={`rounded-2xl px-4 py-3 text-center font-mono text-lg font-bold ${remainingSeconds !== null && remainingSeconds <= 60 ? "bg-red-500" : "bg-white/15"}`}>
            {formatTime(remainingSeconds ?? quiz.timeLimitSeconds)}
            <span className="mt-1 block font-sans text-xs font-medium">time remaining</span>
          </div>
        </div>
        <p className="mt-4 text-sm text-indigo-100">
          {quiz.questions.length} questions · Pass with {Math.round(quiz.passingScore)}% or higher
        </p>
      </header>

      <div className="space-y-4">
        {quiz.questions.map((question, index) => (
          <QuizQuestionCard
            answer={answers[question.id] ?? ""}
            index={index}
            key={question.id}
            onAnswer={(value) => updateAnswer(question.id, value)}
            question={question}
          />
        ))}
      </div>

      {submitError && <p className="rounded-xl bg-red-50 p-3 text-sm text-red-700" role="alert">{submitError}</p>}
      <div className="sticky bottom-4 rounded-2xl border border-slate-200 bg-white/95 p-4 shadow-lg backdrop-blur">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <p className="text-sm text-slate-600">{Object.keys(answers).length} of {quiz.questions.length} answered</p>
          <button className="button-primary" disabled={isSubmitting} onClick={() => void submitQuiz()} type="button">
            {isSubmitting ? "Submitting…" : "Submit Quiz"}
          </button>
        </div>
      </div>
    </div>
  );
}

function QuizQuestionCard({
  question,
  index,
  answer,
  onAnswer,
}: {
  question: QuizQuestion;
  index: number;
  answer: string;
  onAnswer: (answer: string) => void;
}) {
  const type = question.questionType.toUpperCase();
  const options = getOptions(question.options, type);
  return (
    <fieldset className="rounded-3xl border border-slate-200 bg-white p-5 shadow-sm sm:p-7">
      <legend className="sr-only">Question {index + 1}</legend>
      <div className="flex items-start gap-3">
        <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-indigo-50 font-bold text-indigo-700">{index + 1}</span>
        <div className="min-w-0 flex-1">
          <p className="font-semibold leading-7 text-ink">{question.prompt}</p>
          <p className="mt-1 text-xs text-slate-500">{type.replaceAll("_", " ").toLowerCase()} · {question.points} points</p>
        </div>
      </div>
      {type === "SHORT_ANSWER" ? (
        <label className="mt-5 block">
          <span className="sr-only">Your answer</span>
          <input
            autoComplete="off"
            className="field-control"
            onChange={(event) => onAnswer(event.target.value)}
            placeholder="Type your answer"
            type="text"
            value={answer}
          />
        </label>
      ) : (
        <div className="mt-5 grid gap-2 sm:grid-cols-2">
          {options.map((option) => (
            <label
              className={`flex cursor-pointer items-start gap-3 rounded-xl border p-3 transition-colors ${answer === option.value ? "border-leaf bg-emerald-50" : "border-slate-200 hover:border-emerald-300"}`}
              key={option.value}
            >
              <input
                checked={answer === option.value}
                className="mt-1 accent-emerald-700"
                name={`question-${question.id}`}
                onChange={() => onAnswer(option.value)}
                type="radio"
                value={option.value}
              />
              <span className="text-sm leading-6 text-slate-700">{option.label}</span>
            </label>
          ))}
        </div>
      )}
    </fieldset>
  );
}

function getOptions(raw: unknown, questionType: string): Array<{ value: string; label: string }> {
  if (questionType === "TRUE_FALSE" && (!raw || (Array.isArray(raw) && raw.length === 0))) {
    return [{ value: "true", label: "True" }, { value: "false", label: "False" }];
  }
  if (Array.isArray(raw)) {
    return raw.map((option, index) => {
      if (typeof option === "string" || typeof option === "number" || typeof option === "boolean") {
        return { value: String(option), label: String(option) };
      }
      if (option && typeof option === "object") {
        const values = option as Record<string, unknown>;
        const value = values.value ?? values.id ?? values.key ?? index;
        const label = values.label ?? values.text ?? values.name ?? value;
        return { value: String(value), label: String(label) };
      }
      return { value: String(index), label: String(option) };
    });
  }
  if (raw && typeof raw === "object") {
    return Object.entries(raw as Record<string, unknown>).map(([value, label]) => ({
      value,
      label: String(label),
    }));
  }
  return [];
}

export function QuizResultPage() {
  const { id } = useParams();
  const { data, error, retry } = useResource<QuizResult>(`/student/quiz-attempts/${id ?? ""}`);
  if (!data) return <LoadingOrError error={error} loading={!error} retry={retry} />;

  const resultAction = data.recommendedNextAction;
  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <header className={`rounded-3xl p-6 text-white shadow-sm sm:p-8 ${data.passed ? "bg-gradient-to-br from-emerald-800 to-leaf" : "bg-gradient-to-br from-amber-700 to-orange-500"}`}>
        <p className="text-sm font-semibold text-white/80">{data.passed ? "Quiz passed" : "Keep practicing"}</p>
        <h1 className="mt-1 text-3xl font-bold">{data.quizTitle}</h1>
        <p className="mt-3 text-5xl font-extrabold">{Math.round(data.scorePercent)}%</p>
        <p className="mt-2 text-white/90">{data.earnedPoints} of {data.totalPoints} points · {data.passed ? "You reached the passing score." : "Review the explanations and try again."}</p>
        {data.timeExpired && <p className="mt-2 text-sm font-semibold">Time limit reached. Unanswered questions were marked incorrect.</p>}
      </header>

      <div className="grid gap-4 sm:grid-cols-3">
        <ResultMetric label="Accuracy" value={`${Math.round(data.accuracyPercent)}%`} />
        <ResultMetric label="Time taken" value={formatTime(data.timeTakenSeconds)} />
        <ResultMetric label="Previous topic average" value={data.topicPerformance.previousAttempts ? `${Math.round(data.topicPerformance.previousAverageScorePercent)}%` : "First attempt"} />
      </div>

      <section className="rounded-3xl border border-slate-200 bg-white p-5 shadow-sm sm:p-7">
        <h2 className="text-xl font-bold text-ink">Topic performance</h2>
        <p className="mt-2 text-slate-600">{data.topicPerformance.topicTitle}</p>
        <p className="mt-1 text-sm text-slate-500">
          {data.questions.filter((question) => question.correct).length} correct out of {data.questions.length} questions
        </p>
        <div className="mt-4 h-3 overflow-hidden rounded-full bg-slate-100" role="progressbar" aria-valuenow={data.scorePercent} aria-valuemin={0} aria-valuemax={100}>
          <div className="h-full rounded-full bg-leaf" style={{ width: `${Math.min(100, Math.max(0, data.scorePercent))}%` }} />
        </div>
      </section>

      <section className="space-y-3">
        <h2 className="text-xl font-bold text-ink">Answers and explanations</h2>
        {data.questions.map((question, index) => (
          <article className={`rounded-2xl border p-5 ${question.correct ? "border-emerald-200 bg-emerald-50/60" : "border-rose-200 bg-rose-50/50"}`} key={question.questionId}>
            <div className="flex items-start justify-between gap-3">
              <h3 className="font-semibold leading-6 text-ink">{index + 1}. {question.prompt}</h3>
              <span className={`shrink-0 rounded-full px-3 py-1 text-xs font-bold ${question.correct ? "bg-emerald-100 text-emerald-800" : "bg-rose-100 text-rose-800"}`}>
                {question.correct ? "Correct" : "Incorrect"}
              </span>
            </div>
            <p className="mt-3 text-sm text-slate-600">Your answer: {question.submittedAnswer || "Not answered"}</p>
            {!question.correct && <p className="mt-1 text-sm font-medium text-ink">Correct answer: {question.correctAnswers.join(" / ")}</p>}
            {question.explanation && <p className="mt-3 border-t border-slate-200/70 pt-3 text-sm leading-6 text-slate-700">{question.explanation}</p>}
            <p className="mt-2 text-xs text-slate-500">{question.earnedPoints} / {question.totalPoints} points</p>
            {!question.correct && data.topicPerformance.objectiveId && (
              <Link
                className="mt-3 inline-flex text-sm font-semibold text-leaf hover:underline"
                to={`/ai-tutor?objectiveId=${data.topicPerformance.objectiveId}&topicId=${data.topicPerformance.topicId}&attemptId=${data.attemptId}&questionId=${question.questionId}`}
              >
                Ask the tutor about this answer
              </Link>
            )}
          </article>
        ))}
      </section>

      <section className="rounded-3xl border border-indigo-100 bg-indigo-50 p-5 sm:p-7">
        <h2 className="text-lg font-bold text-ink">Recommended next step</h2>
        <p className="mt-2 leading-6 text-slate-700">{resultAction.message}</p>
        <div className="mt-4 flex flex-wrap gap-3">
          <Link className="button-primary" to={resultAction.path}>
            {["REVIEW_TOPIC", "REINFORCEMENT", "ADDITIONAL_PRACTICE"].includes(resultAction.action)
              ? "Review recommended lesson"
              : "Continue learning"}
          </Link>
          <Link className="button-secondary" to={`/quiz/${data.quizId}`}>Practice quiz again</Link>
        </div>
      </section>
    </div>
  );
}

function ResultMetric({ label, value }: { label: string; value: string }) {
  return (
    <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm">
      <p className="text-2xl font-bold text-ink">{value}</p>
      <p className="mt-1 text-sm text-slate-500">{label}</p>
    </div>
  );
}

function formatTime(seconds: number): string {
  const safeSeconds = Math.max(0, Math.floor(seconds));
  const minutes = Math.floor(safeSeconds / 60);
  const remaining = safeSeconds % 60;
  return `${String(minutes).padStart(2, "0")}:${String(remaining).padStart(2, "0")}`;
}
