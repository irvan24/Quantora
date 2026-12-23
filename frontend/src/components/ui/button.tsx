import type { ButtonHTMLAttributes } from "react";

type Variant = "primary" | "accent" | "secondary" | "quiet";

/**
 * Colors, typography and disabled state per role. Sizing (height, padding) stays with the
 * caller, because each screen uses its own and unifying them would shift layouts.
 */
const VARIANTS: Record<Variant, string> = {
  primary: "rounded-[10px] bg-cta font-semibold text-white hover:bg-cta-hover disabled:opacity-60",
  accent: "rounded-[10px] bg-link font-semibold text-on-link hover:bg-link-hover disabled:opacity-60",
  secondary: "rounded-[10px] border border-edge font-medium text-secondary hover:bg-hairline hover:text-foreground disabled:opacity-60",
  quiet: "rounded-[10px] bg-hairline font-medium text-secondary hover:bg-surface-hover hover:text-foreground disabled:opacity-60",
};

export function buttonClass(variant: Variant, className = "") {
  return `${VARIANTS[variant]} ${className}`.trim();
}

export function Button({
  variant = "primary",
  className = "",
  type = "button",
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant }) {
  return <button type={type} className={buttonClass(variant, className)} {...props} />;
}
