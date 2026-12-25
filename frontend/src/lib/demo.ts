export const SAPIO_AI_HOME = "/sapio-ai";

export function isPublicDemo() {
  return process.env.NEXT_PUBLIC_SAPIO_PUBLIC_DEMO === "true";
}

export function signedInHome() {
  return isPublicDemo() ? "/" : "/home";
}

export function isDemoPublicPath(pathname: string) {
  if (pathname === "/" || pathname === SAPIO_AI_HOME || pathname.startsWith(`${SAPIO_AI_HOME}/`)) return true;
  return false;
}

export function demoRedirectPath(pathname: string) {
  if (!isPublicDemo() || isDemoPublicPath(pathname)) return null;
  if (pathname.startsWith("/api/") || pathname.startsWith("/_next/")) return null;
  return "/";
}
