import { ResearchNavigation } from "@/components/research/research-navigation";

export default function ResearchLayout({ children }: { children: React.ReactNode }) {
  return (
    <div className="mx-auto flex w-full max-w-[1200px] flex-col gap-8 px-4 pt-5 pb-12 sm:px-8 sm:pt-7 lg:px-10">
      <ResearchNavigation />
      {children}
    </div>
  );
}
