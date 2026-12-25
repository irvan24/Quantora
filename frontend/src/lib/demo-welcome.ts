export const DEMO_WELCOME_KEY = "sapio.demo.welcome.dismissed";
export const OPEN_DEMO_WELCOME_EVENT = "sapio:open-demo-welcome";

export function hasDismissedDemoWelcome() {
  try {
    return window.localStorage.getItem(DEMO_WELCOME_KEY) === "true";
  } catch {
    return false;
  }
}

export function dismissDemoWelcome() {
  try {
    window.localStorage.setItem(DEMO_WELCOME_KEY, "true");
  } catch {
    // Closing still works for this visit when storage is unavailable.
  }
}

export function openDemoWelcome() {
  window.dispatchEvent(new Event(OPEN_DEMO_WELCOME_EVENT));
}
