"use client";

type OptionCardProps = {
  selected: boolean;
  onClick: () => void;
  title: string;
  subtitle?: string;
  compact?: boolean;
  muted?: boolean;
  className?: string;
};

export function OptionCard({
  selected,
  onClick,
  title,
  subtitle,
  compact = false,
  muted = false,
  className = "",
}: OptionCardProps) {
  return (
    <button
      type="button"
      role="radio"
      aria-checked={selected}
      onClick={onClick}
      className={`w-full rounded-xl border bg-surface-raised text-left hover:bg-surface-hover ${
        compact ? "px-[15px] py-3" : "px-[15px] py-3.5"
      } ${selected ? "border-cta bg-surface-selected" : "border-line-strong"} ${className}`}
    >
      <div className={`text-sm font-semibold ${muted && !selected ? "text-muted" : "text-foreground"}`}>{title}</div>
      {subtitle ? <div className="mt-1 text-[12.5px] leading-relaxed text-muted">{subtitle}</div> : null}
    </button>
  );
}

export function OptionChip({
  selected,
  onClick,
  label,
  muted = false,
  multi = false,
}: {
  selected: boolean;
  onClick: () => void;
  label: string;
  muted?: boolean;
  multi?: boolean;
}) {
  return (
    <button
      type="button"
      role={multi ? "checkbox" : "radio"}
      aria-checked={selected}
      onClick={onClick}
      className={`rounded-full border px-[17px] py-2 text-[13.5px] font-medium hover:bg-surface-hover ${
        selected ? "border-cta bg-surface-selected text-foreground" : `border-line-strong ${muted ? "text-muted" : "text-secondary"}`
      }`}
    >
      {label}
    </button>
  );
}
