import { useState, type FormEvent, type ReactNode } from "react";
import { Link, Navigate, useLocation, useNavigate, useSearchParams } from "react-router-dom";
import { ApiError, apiRequest } from "../api/client";
import { useAuth } from "../auth/AuthContext";
import { translate } from "../i18n/messages";
import { StatusPanel } from "../components/StatusPanel";

interface LocationState {
  from?: { pathname?: string };
  message?: string;
}

export function LoginPage() {
  const { login, status, user } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [identifier, setIdentifier] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [submitting, setSubmitting] = useState(false);

  if (status === "authenticated" && user) {
    return <Navigate to={user.role === "ADMIN" ? "/admin" : "/dashboard"} replace />;
  }
  if (status === "loading") {
    return <AuthPageFrame><StatusPanel kind="loading" /></AuthPageFrame>;
  }
  if (status === "error") {
    return <AuthPageFrame><StatusPanel kind="error" /></AuthPageFrame>;
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    setSubmitting(true);
    try {
      await login(identifier.trim(), password);
      const state = location.state as LocationState | null;
      navigate(state?.from?.pathname ?? "/dashboard", { replace: true });
    } catch (reason) {
      setError(errorMessage(reason));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <AuthPageFrame>
      <AuthCard title={translate("login")} intro={translate("loginIntro")}>
        <form className="space-y-4" onSubmit={(event) => void handleSubmit(event)}>
          <Field label={translate("identifier")} name="identifier" value={identifier} onChange={setIdentifier} autoComplete="username" />
          <Field label={translate("password")} name="password" value={password} onChange={setPassword} type="password" autoComplete="current-password" />
          {(error || (location.state as LocationState | null)?.message) && (
            <FormError message={error || (location.state as LocationState).message!} />
          )}
          <div className="flex justify-end">
            <Link className="text-sm font-semibold text-leaf hover:underline" to="/forgot-password">
              {translate("forgotPassword")}
            </Link>
          </div>
          <button className="button-primary w-full" disabled={submitting} type="submit">
            {submitting ? translate("submitting") : translate("login")}
          </button>
        </form>
        <p className="mt-6 text-center text-sm text-slate-600">
          {translate("noAccount")}{" "}
          <Link className="font-semibold text-leaf hover:underline" to="/signup">
            {translate("signup")}
          </Link>
        </p>
      </AuthCard>
    </AuthPageFrame>
  );
}

export function SignupPage() {
  const { signup, status, user } = useAuth();
  const navigate = useNavigate();
  const [username, setUsername] = useState("");
  const [displayName, setDisplayName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [error, setError] = useState("");
  const [submitting, setSubmitting] = useState(false);

  if (status === "authenticated" && user) {
    return <Navigate to={user.role === "ADMIN" ? "/admin" : "/dashboard"} replace />;
  }
  if (status === "loading") {
    return <AuthPageFrame><StatusPanel kind="loading" /></AuthPageFrame>;
  }
  if (status === "error") {
    return <AuthPageFrame><StatusPanel kind="error" /></AuthPageFrame>;
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    if (password !== confirmPassword) {
      setError(translate("passwordMismatch"));
      return;
    }
    setSubmitting(true);
    try {
      await signup({ username: username.trim(), displayName: displayName.trim(), email: email.trim(), password });
      navigate("/dashboard", { replace: true });
    } catch (reason) {
      setError(errorMessage(reason));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <AuthPageFrame>
      <AuthCard title={translate("signup")} intro={translate("signupIntro")}>
        <form className="space-y-4" onSubmit={(event) => void handleSubmit(event)}>
          <Field label={translate("displayName")} name="displayName" value={displayName} onChange={setDisplayName} autoComplete="name" />
          <Field label={translate("username")} name="username" value={username} onChange={setUsername} autoComplete="username" minLength={3} maxLength={80} />
          <Field label={translate("email")} name="email" value={email} onChange={setEmail} type="email" autoComplete="email" maxLength={254} />
          <Field label={translate("password")} name="password" value={password} onChange={setPassword} type="password" autoComplete="new-password" minLength={10} maxLength={72} />
          <Field label={translate("confirmPassword")} name="confirmPassword" value={confirmPassword} onChange={setConfirmPassword} type="password" autoComplete="new-password" minLength={10} maxLength={72} />
          {error && <FormError message={error} />}
          <button className="button-primary w-full" disabled={submitting} type="submit">
            {submitting ? translate("submitting") : translate("signup")}
          </button>
        </form>
        <p className="mt-6 text-center text-sm text-slate-600">
          {translate("haveAccount")}{" "}
          <Link className="font-semibold text-leaf hover:underline" to="/login">
            {translate("login")}
          </Link>
        </p>
      </AuthCard>
    </AuthPageFrame>
  );
}

export function ForgotPasswordPage() {
  const [email, setEmail] = useState("");
  const [error, setError] = useState("");
  const [success, setSuccess] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    setSubmitting(true);
    try {
      await apiRequest<{ message: string }>("/auth/forgot-password", {
        method: "POST",
        body: { email: email.trim() },
      });
      setSuccess(true);
    } catch (reason) {
      setError(errorMessage(reason));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <AuthPageFrame>
      <AuthCard title={translate("forgotPassword")} intro={translate("forgotIntro")}>
        {success ? (
          <div className="rounded-xl border border-emerald-200 bg-emerald-50 p-4 text-sm leading-6 text-emerald-900" role="status">
            {translate("resetRequestAccepted")}
          </div>
        ) : (
          <form className="space-y-4" onSubmit={(event) => void handleSubmit(event)}>
            <Field label={translate("email")} name="email" value={email} onChange={setEmail} type="email" autoComplete="email" maxLength={254} />
            {error && <FormError message={error} />}
            <button className="button-primary w-full" disabled={submitting} type="submit">
              {submitting ? translate("submitting") : translate("sendResetLink")}
            </button>
          </form>
        )}
        <p className="mt-6 text-center text-sm">
          <Link className="font-semibold text-leaf hover:underline" to="/login">
            {translate("backToLogin")}
          </Link>
        </p>
      </AuthCard>
    </AuthPageFrame>
  );
}

export function ResetPasswordPage() {
  const [searchParams] = useSearchParams();
  const token = searchParams.get("token") ?? "";
  const [password, setPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [error, setError] = useState("");
  const [success, setSuccess] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    if (!token) {
      setError(translate("resetTokenMissing"));
      return;
    }
    if (password !== confirmPassword) {
      setError(translate("passwordMismatch"));
      return;
    }
    setSubmitting(true);
    try {
      await apiRequest<void>("/auth/reset-password", {
        method: "POST",
        body: { token, newPassword: password },
      });
      setSuccess(true);
    } catch (reason) {
      setError(errorMessage(reason));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <AuthPageFrame>
      <AuthCard title={translate("resetPassword")} intro={translate("resetIntro")}>
        {success ? (
          <div className="space-y-4">
            <p className="rounded-xl border border-emerald-200 bg-emerald-50 p-4 text-sm leading-6 text-emerald-900" role="status">
              {translate("passwordResetComplete")}
            </p>
            <Link className="button-primary w-full" to="/login">
              {translate("login")}
            </Link>
          </div>
        ) : (
          <form className="space-y-4" onSubmit={(event) => void handleSubmit(event)}>
            <Field label={translate("newPassword")} name="newPassword" value={password} onChange={setPassword} type="password" autoComplete="new-password" minLength={10} maxLength={72} />
            <Field label={translate("confirmPassword")} name="confirmNewPassword" value={confirmPassword} onChange={setConfirmPassword} type="password" autoComplete="new-password" minLength={10} maxLength={72} />
            {error && <FormError message={error} />}
            <button className="button-primary w-full" disabled={submitting || !token} type="submit">
              {submitting ? translate("submitting") : translate("resetPassword")}
            </button>
            {!token && <p className="text-sm text-red-700">{translate("resetTokenMissing")}</p>}
          </form>
        )}
        {!success && (
          <p className="mt-6 text-center text-sm">
            <Link className="font-semibold text-leaf hover:underline" to="/forgot-password">
              {translate("sendResetLink")}
            </Link>
          </p>
        )}
      </AuthCard>
    </AuthPageFrame>
  );
}

function AuthPageFrame({ children }: { children: ReactNode }) {
  return (
    <main className="flex min-h-screen items-center justify-center bg-paper px-4 py-8">
      <div className="w-full max-w-md">
        <Link className="mb-6 flex items-center justify-center gap-3 text-ink" to="/">
          <span className="flex h-11 w-11 items-center justify-center rounded-2xl bg-leaf text-xl text-white">✿</span>
          <span className="text-lg font-bold">{translate("appName")}</span>
        </Link>
        {children}
        <p className="mt-5 text-center text-xs text-slate-500">{translate("lightweight")}</p>
      </div>
    </main>
  );
}

function AuthCard({ children, title, intro }: { children: ReactNode; title: string; intro: string }) {
  return (
    <section className="rounded-3xl border border-slate-200 bg-white p-6 shadow-sm sm:p-8">
      <h1 className="text-2xl font-bold tracking-tight text-ink">{title}</h1>
      <p className="mb-6 mt-2 text-sm leading-6 text-slate-600">{intro}</p>
      {children}
    </section>
  );
}

function Field({
  label,
  name,
  value,
  onChange,
  type = "text",
  autoComplete,
  minLength,
  maxLength,
}: {
  label: string;
  name: string;
  value: string;
  onChange: (value: string) => void;
  type?: string;
  autoComplete?: string;
  minLength?: number;
  maxLength?: number;
}) {
  return (
    <label className="block text-sm font-medium text-ink" htmlFor={name}>
      {label}
      <input
        autoComplete={autoComplete}
        className="field-control mt-1.5"
        id={name}
        maxLength={maxLength}
        minLength={minLength}
        name={name}
        onChange={(event) => onChange(event.target.value)}
        required
        type={type}
        value={value}
      />
    </label>
  );
}

function FormError({ message }: { message: string }) {
  return (
    <p className="rounded-xl border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800" role="alert">
      {message}
    </p>
  );
}

function errorMessage(error: unknown): string {
  if (error instanceof ApiError && error.code === "NETWORK_ERROR") {
    return translate("networkError");
  }
  if (error instanceof ApiError) {
    if (error.code === "INVALID_CREDENTIALS") return translate("invalidCredentials");
    if (error.code === "ACCOUNT_ALREADY_EXISTS") return translate("accountAlreadyExists");
    if (error.code === "FORBIDDEN") return translate("forbidden");
    if (error.code === "VALIDATION_ERROR") return translate("requestFailed");
  }
  return error instanceof Error ? error.message : translate("networkError");
}
