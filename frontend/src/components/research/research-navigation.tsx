"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { researchSections } from "./research-sections";

const home = { href: "/research", label: "Home" };

export function ResearchNavigation() {
  const pathname = usePathname();

  return (
    <nav aria-label="Research spaces" className="flex flex-wrap justify-center gap-1 text-sm sm:justify-start">
      {[home, ...researchSections].map(({ href, label }) => {
        const current = pathname === href;
        const active = current || (href !== home.href && pathname.startsWith(`${href}/`));
        return (
          <Link
            key={href}
            href={href}
            aria-label={href === home.href ? "Research home" : undefined}
            aria-current={current ? "page" : undefined}
            className={`rounded-lg px-2.5 py-2 sm:px-3 font-semibold motion-safe:transition-colors ${active
              ? "bg-surface-selected text-foreground"
              : "text-muted hover:bg-surface-hover hover:text-foreground"}`}
          >
            {label}
          </Link>
        );
      })}
    </nav>
  );
}
