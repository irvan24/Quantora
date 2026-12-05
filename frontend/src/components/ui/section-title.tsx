/** A section heading with a short hint next to it. */
export function SectionTitle({ title, hint, hintClassName = "text-subtle" }: { title: string; hint: string; hintClassName?: string }) {
  return (
    <div className="flex flex-wrap items-baseline gap-3">
      <h2 className="text-[17px] font-medium tracking-[-0.01em] text-foreground">{title}</h2>
      <span className={`text-[12.5px] ${hintClassName}`}>{hint}</span>
    </div>
  );
}
