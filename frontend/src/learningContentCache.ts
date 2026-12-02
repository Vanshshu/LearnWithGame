const CACHE_VERSION_KEY = "learning.approved-content.version";
const CACHE_KEY_PREFIX = "learning.approved-content.v1";
const CACHE_TTL_MS = 6 * 60 * 60 * 1000;

interface CacheEntry<T> {
  savedAt: number;
  data: T;
}

function version() {
  return localStorage.getItem(CACHE_VERSION_KEY) ?? "1";
}

function key(userId: number, objectiveId: string) {
  return `${CACHE_KEY_PREFIX}.${version()}.${userId}.${objectiveId}`;
}

export function readApprovedContentCache<T>(userId: number, objectiveId: string): T | null {
  try {
    const cacheKey = key(userId, objectiveId);
    const encoded = localStorage.getItem(cacheKey);
    if (!encoded) return null;
    const entry = JSON.parse(encoded) as CacheEntry<T>;
    if (!entry || !entry.data || typeof entry.data !== "object"
      || !Number.isFinite(entry.savedAt) || Date.now() - entry.savedAt > CACHE_TTL_MS) {
      localStorage.removeItem(cacheKey);
      return null;
    }
    return entry.data;
  } catch {
    return null;
  }
}

export function writeApprovedContentCache<T>(userId: number, objectiveId: string, data: T): void {
  try {
    localStorage.setItem(key(userId, objectiveId), JSON.stringify({ savedAt: Date.now(), data }));
  } catch {
    return;
  }
}

export function invalidateApprovedContentCache(): void {
  try {
    const previous = Number(localStorage.getItem(CACHE_VERSION_KEY) ?? "0");
    const nextVersion = String(Math.max(Date.now(), previous + 1));
    localStorage.setItem(CACHE_VERSION_KEY, nextVersion);
    for (let index = localStorage.length - 1; index >= 0; index -= 1) {
      const cacheKey = localStorage.key(index);
      if (cacheKey?.startsWith(`${CACHE_KEY_PREFIX}.`)) localStorage.removeItem(cacheKey);
    }
  } catch {
    return;
  }
}
