/** Shared date formatting. Every helper returns null for a missing or unparseable value. */

export function parseDate(value: string | null | undefined) {
  if (!value) {
    return null;
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date;
}

/** "Oct 29, 2026" */
export function formatShortDate(value: string | null | undefined) {
  const date = parseDate(value);
  return date ? new Intl.DateTimeFormat("en-US", { month: "short", day: "numeric", year: "numeric" }).format(date) : null;
}

/** "29 October 2026" */
export function formatLongDate(value: string | null | undefined) {
  const date = parseDate(value);
  return date ? new Intl.DateTimeFormat("en-GB", { day: "numeric", month: "long", year: "numeric" }).format(date) : null;
}

/** "29 Oct 2026, 15:33", or "29 Oct, 15:33" without the year. */
export function formatDateTime(value: string | null | undefined, { year = true }: { year?: boolean } = {}) {
  const date = parseDate(value);
  return date
    ? new Intl.DateTimeFormat("en-GB", {
        day: "numeric",
        month: "short",
        year: year ? "numeric" : undefined,
        hour: "2-digit",
        minute: "2-digit",
      }).format(date)
    : null;
}

/** "Just now", "3 hours ago", "Yesterday", then a short date. */
export function formatRelativeTime(value: string | null | undefined) {
  const date = parseDate(value);
  if (!date) {
    return null;
  }
  const seconds = Math.round((Date.now() - date.getTime()) / 1000);
  if (seconds < 60) {
    return "Just now";
  }
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) {
    return `${minutes} minute${minutes === 1 ? "" : "s"} ago`;
  }
  const hours = Math.round(minutes / 60);
  if (hours < 24) {
    return hours === 1 ? "An hour ago" : `${hours} hours ago`;
  }
  const days = Math.round(hours / 24);
  if (days === 1) {
    return "Yesterday";
  }
  if (days < 7) {
    return `${days} days ago`;
  }
  if (days < 30) {
    const weeks = Math.round(days / 7);
    return `${weeks} week${weeks === 1 ? "" : "s"} ago`;
  }
  return new Intl.DateTimeFormat("en-GB", { day: "numeric", month: "short" }).format(date);
}
