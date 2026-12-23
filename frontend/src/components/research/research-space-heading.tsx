export function ResearchSpaceHeading({ title, description }: { title: string; description: string }) {
  return (
    <header className="max-w-2xl">
      <h1 className="text-3xl font-semibold tracking-tight sm:text-[36px]">{title}</h1>
      <p className="mt-2 text-sm leading-relaxed text-muted sm:text-base">{description}</p>
    </header>
  );
}
