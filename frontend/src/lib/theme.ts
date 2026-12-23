export type SapioTheme = "dark" | "light";
export type ThemePreference = SapioTheme | "system";

const storageKey = "sapio.theme";
const changeEvent = "sapio-theme-change";
const darkScheme = "(prefers-color-scheme: dark)";

// Set the selectors before the first paint. Only the authenticated shell consumes them.
export const themeBootstrap = `(() => {
  let saved;
  try { saved = localStorage.getItem(${JSON.stringify(storageKey)}); } catch {}
  const system = matchMedia(${JSON.stringify(darkScheme)});
  const preference = saved === "light" || saved === "system" ? saved : "dark";
  document.documentElement.dataset.sapioThemePreference = preference;
  document.documentElement.dataset.sapioTheme = preference === "system"
    ? (system.matches ? "dark" : "light")
    : preference;

  system.addEventListener("change", (event) => {
    if (document.documentElement.dataset.sapioThemePreference === "system") {
      document.documentElement.dataset.sapioTheme = event.matches ? "dark" : "light";
      window.dispatchEvent(new Event(${JSON.stringify(changeEvent)}));
    }
  });
})();`;

export function getTheme(): SapioTheme {
  return document.documentElement.dataset.sapioTheme === "light" ? "light" : "dark";
}

export function getThemePreference(): ThemePreference {
  const preference = document.documentElement.dataset.sapioThemePreference;
  return preference === "system" ? "system" : getTheme();
}

export function getServerTheme(): SapioTheme {
  return "dark";
}

function applyTheme(preference: ThemePreference) {
  document.documentElement.dataset.sapioThemePreference = preference;
  document.documentElement.dataset.sapioTheme =
    preference === "system" ? (window.matchMedia(darkScheme).matches ? "dark" : "light") : preference;
}

export function setTheme(preference: ThemePreference) {
  applyTheme(preference);
  try {
    localStorage.setItem(storageKey, preference);
  } catch {
    // The theme still works for the current page if storage is unavailable.
  }
  window.dispatchEvent(new Event(changeEvent));
}

export function subscribeToTheme(onChange: () => void) {
  function syncFromStorage(event: StorageEvent) {
    if (event.key !== storageKey && event.key !== null) return;
    const saved = event.newValue;
    applyTheme(saved === "light" || saved === "system" ? saved : "dark");
    onChange();
  }

  window.addEventListener(changeEvent, onChange);
  window.addEventListener("storage", syncFromStorage);
  return () => {
    window.removeEventListener(changeEvent, onChange);
    window.removeEventListener("storage", syncFromStorage);
  };
}
