import { translate } from "../i18n/messages";

interface StatusPanelProps {
  kind: "loading" | "error" | "empty";
  title?: string;
  description?: string;
  onRetry?: () => void;
}

export function StatusPanel({ kind, title, description, onRetry }: StatusPanelProps) {
  const isLoading = kind === "loading";
  const defaultTitle = isLoading
    ? translate("loading")
    : kind === "empty"
      ? translate("emptyTitle")
      : translate("networkError");

  return (
    <section
      className="rounded-2xl border border-slate-200 bg-white p-6 text-center shadow-sm"
      aria-live="polite"
      role={isLoading ? "status" : "region"}
    >
      <div className="mx-auto mb-3 flex h-10 w-10 items-center justify-center rounded-full bg-paper text-leaf">
        {isLoading ? <span className="animate-pulse">•••</span> : kind === "empty" ? "✦" : "!"}
      </div>
      <h2 className="font-semibold text-ink">{title ?? defaultTitle}</h2>
      {(description || kind === "empty") && (
        <p className="mx-auto mt-2 max-w-md text-sm leading-6 text-slate-600">
          {description ?? translate("emptyDescription")}
        </p>
      )}
      {onRetry && (
        <button className="button-secondary mt-4" onClick={onRetry} type="button">
          {translate("tryAgain")}
        </button>
      )}
    </section>
  );
}
