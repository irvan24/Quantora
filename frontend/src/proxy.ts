import { NextResponse } from "next/server";
import type { NextRequest } from "next/server";
import { demoRedirectPath, isPublicDemo } from "@/lib/demo";

export function proxy(request: NextRequest) {
  const pathname = request.nextUrl.pathname;
  if (isPublicDemo() && pathname === "/") {
    return NextResponse.rewrite(new URL("/sapio-ai", request.url));
  }
  const destination = demoRedirectPath(pathname);
  if (!destination) return NextResponse.next();
  return NextResponse.redirect(new URL(destination, request.url));
}

export const config = {
  matcher: ["/((?!api|_next/static|_next/image|favicon.ico|.*\\..*).*)"],
};
