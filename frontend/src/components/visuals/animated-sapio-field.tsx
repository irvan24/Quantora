"use client";

import { useEffect, useRef } from "react";

export function AnimatedSapioField() {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const element = ref.current;
    if (!element) return;
    let cancelled = false;
    let dispose: (() => void) | undefined;
    let loading = false;
    const observer = new IntersectionObserver(
      ([entry]) => {
        if (!entry?.isIntersecting || loading) return;
        loading = true;
        void import("@/lib/sapio-field/renderer")
          .then(({ createSapioField }) => {
            if (cancelled) return;
            dispose = createSapioField(element, () => {
              element.dataset.state = "unavailable";
            });
          })
          .catch(() => {
            if (!cancelled) element.dataset.state = "unavailable";
          });
      },
      { rootMargin: "300px" },
    );
    observer.observe(element);
    return () => {
      cancelled = true;
      observer.disconnect();
      dispose?.();
    };
  }, []);
  return (
    <div
      ref={ref}
      aria-hidden="true"
      className="pointer-events-none absolute inset-0 -z-10 bg-[#030405]"
      data-footer-background
    />
  );
}
