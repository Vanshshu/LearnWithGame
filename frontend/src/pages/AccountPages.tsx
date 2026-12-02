import { useEffect, useState, type FormEvent } from "react";
import { ApiError, apiRequest, getAccessToken } from "../api/client";
import { StatusPanel } from "../components/StatusPanel";

interface StudentProfile {
  id: number;
  username: string;
  email: string;
  displayName: string;
  preferredLanguage: "en" | "hi" | "or";
  xp: number;
  level: number;
  coins: number;
  currentStreak: number;
}

function useProfile() {
  const [profile, setProfile] = useState<StudentProfile | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [reload, setReload] = useState(0);
  const token = getAccessToken();

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    if (!token) {
      setError("Your session has expired. Please sign in again.");
      setLoading(false);
      return () => { active = false; };
    }
    void apiRequest<StudentProfile>("/student/profile", { token })
      .then((result) => {
        if (active) setProfile(result);
      })
      .catch(() => {
        if (active) setError("We could not load your profile. Check your connection and try again.");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => { active = false; };
  }, [token, reload]);

  return { profile, error, loading, token, retry: () => setReload((value) => value + 1), setProfile };
}

function PageFrame({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div className="space-y-6">
      <header>
        <p className="text-sm font-semibold text-leaf">Student account</p>
        <h1 className="mt-1 text-3xl font-bold text-ink">{title}</h1>
      </header>
      {children}
    </div>
  );
}

export function ProfilePage() {
  const { profile, error, loading, token, retry, setProfile } = useProfile();
  const [displayName, setDisplayName] = useState("");
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    if (profile) setDisplayName(profile.displayName);
  }, [profile]);

  async function saveProfile(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!token || !displayName.trim()) return;
    setSaving(true);
    setFormError(null);
    setNotice(null);
    try {
      const updated = await apiRequest<StudentProfile>("/student/profile", {
        method: "PUT",
        token,
        body: { displayName: displayName.trim() },
      });
      setProfile(updated);
      setNotice("Your profile was updated.");
    } catch (cause) {
      setFormError(cause instanceof ApiError ? cause.message : "Your profile could not be updated.");
    } finally {
      setSaving(false);
    }
  }

  if (loading) return <StatusPanel kind="loading" />;
  if (error || !profile) {
    return <StatusPanel kind="error" description={error ?? "Profile unavailable."} onRetry={retry} />;
  }

  return (
    <PageFrame title="Your profile">
      <section className="grid gap-5 rounded-3xl border border-slate-200 bg-white p-6 sm:grid-cols-[1fr_auto] sm:items-center">
        <div>
          <h2 className="text-2xl font-bold text-ink">{profile.displayName}</h2>
          <p className="mt-1 text-slate-600">@{profile.username} · {profile.email}</p>
        </div>
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
          <Metric label="Level" value={profile.level} />
          <Metric label="XP" value={profile.xp.toLocaleString()} />
          <Metric label="Coins" value={profile.coins.toLocaleString()} />
          <Metric label="Streak" value={`${profile.currentStreak} days`} />
        </div>
      </section>
      <form className="max-w-2xl space-y-4 rounded-3xl border border-slate-200 bg-white p-6" onSubmit={(event) => void saveProfile(event)}>
        <h2 className="text-lg font-bold text-ink">Profile details</h2>
        <label className="block text-sm font-medium text-slate-700" htmlFor="display-name">
          Display name
          <input
            autoComplete="name"
            className="field-control mt-2"
            id="display-name"
            maxLength={120}
            onChange={(event) => setDisplayName(event.target.value)}
            required
            value={displayName}
          />
        </label>
        {formError && <p className="text-sm text-red-700" role="alert">{formError}</p>}
        {notice && <p className="text-sm text-emerald-800" role="status">{notice}</p>}
        <button className="button-primary" disabled={saving || !displayName.trim()} type="submit">
          {saving ? "Saving…" : "Save profile"}
        </button>
      </form>
    </PageFrame>
  );
}

export function SettingsPage() {
  const { profile, error, loading, token, retry, setProfile } = useProfile();
  const [language, setLanguage] = useState<StudentProfile["preferredLanguage"]>("en");
  const [languageBusy, setLanguageBusy] = useState(false);
  const [languageMessage, setLanguageMessage] = useState<string | null>(null);
  const [languageError, setLanguageError] = useState<string | null>(null);
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [passwordBusy, setPasswordBusy] = useState(false);
  const [passwordMessage, setPasswordMessage] = useState<string | null>(null);
  const [passwordError, setPasswordError] = useState<string | null>(null);

  useEffect(() => {
    if (profile) setLanguage(profile.preferredLanguage);
  }, [profile]);

  async function saveLanguage(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!token) return;
    setLanguageBusy(true);
    setLanguageMessage(null);
    setLanguageError(null);
    try {
      const updated = await apiRequest<StudentProfile>("/student/settings/language", {
        method: "PUT",
        token,
        body: { language },
      });
      setProfile(updated);
      setLanguageMessage("Language preference saved. Translation coverage will expand in a future update.");
    } catch (cause) {
      setLanguageError(cause instanceof ApiError ? cause.message : "Language preference could not be saved.");
    } finally {
      setLanguageBusy(false);
    }
  }

  async function changePassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!token) return;
    setPasswordBusy(true);
    setPasswordMessage(null);
    setPasswordError(null);
    try {
      await apiRequest<void>("/student/settings/password", {
        method: "PUT",
        token,
        body: { currentPassword, newPassword },
      });
      setCurrentPassword("");
      setNewPassword("");
      setPasswordMessage("Password updated. Other active sessions have been signed out.");
    } catch (cause) {
      setPasswordError(cause instanceof ApiError ? cause.message : "Password could not be updated.");
    } finally {
      setPasswordBusy(false);
    }
  }

  if (loading) return <StatusPanel kind="loading" />;
  if (error || !profile) {
    return <StatusPanel kind="error" description={error ?? "Settings unavailable."} onRetry={retry} />;
  }

  return (
    <PageFrame title="Settings">
      <div className="grid max-w-4xl gap-5 lg:grid-cols-2">
        <form className="space-y-4 rounded-3xl border border-slate-200 bg-white p-6" onSubmit={(event) => void saveLanguage(event)}>
          <div>
            <h2 className="text-lg font-bold text-ink">Language preference</h2>
            <p className="mt-1 text-sm text-slate-600">Choose a language preference for future translated content.</p>
          </div>
          <label className="block text-sm font-medium text-slate-700" htmlFor="language">
            Preferred language
            <select
              className="field-control mt-2"
              id="language"
              onChange={(event) => setLanguage(event.target.value as StudentProfile["preferredLanguage"])}
              value={language}
            >
              <option value="en">English</option>
              <option value="hi">Hindi</option>
              <option value="or">Odia</option>
            </select>
          </label>
          {languageError && <p className="text-sm text-red-700" role="alert">{languageError}</p>}
          {languageMessage && <p className="text-sm text-emerald-800" role="status">{languageMessage}</p>}
          <button className="button-primary" disabled={languageBusy} type="submit">
            {languageBusy ? "Saving…" : "Save language"}
          </button>
        </form>

        <form className="space-y-4 rounded-3xl border border-slate-200 bg-white p-6" onSubmit={(event) => void changePassword(event)}>
          <div>
            <h2 className="text-lg font-bold text-ink">Change password</h2>
            <p className="mt-1 text-sm text-slate-600">Use at least 10 characters. Your current session will remain active.</p>
          </div>
          <label className="block text-sm font-medium text-slate-700" htmlFor="current-password">
            Current password
            <input
              autoComplete="current-password"
              className="field-control mt-2"
              id="current-password"
              minLength={10}
              onChange={(event) => setCurrentPassword(event.target.value)}
              required
              type="password"
              value={currentPassword}
            />
          </label>
          <label className="block text-sm font-medium text-slate-700" htmlFor="new-password">
            New password
            <input
              autoComplete="new-password"
              className="field-control mt-2"
              id="new-password"
              minLength={10}
              onChange={(event) => setNewPassword(event.target.value)}
              required
              type="password"
              value={newPassword}
            />
          </label>
          {passwordError && <p className="text-sm text-red-700" role="alert">{passwordError}</p>}
          {passwordMessage && <p className="text-sm text-emerald-800" role="status">{passwordMessage}</p>}
          <button className="button-primary" disabled={passwordBusy || !currentPassword || !newPassword} type="submit">
            {passwordBusy ? "Updating…" : "Update password"}
          </button>
        </form>
      </div>
    </PageFrame>
  );
}

function Metric({ label, value }: { label: string; value: string | number }) {
  return (
    <div className="rounded-2xl bg-emerald-50 px-4 py-3 text-center">
      <p className="text-lg font-bold text-leaf">{value}</p>
      <p className="text-xs text-slate-600">{label}</p>
    </div>
  );
}
