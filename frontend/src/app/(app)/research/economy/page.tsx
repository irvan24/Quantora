import Link from "next/link";
import { ArrowDown, ArrowRight, Globe2, MapPin } from "lucide-react";
import { EconomyCountries } from "@/components/research/economy/economy-countries";
import { ResearchSpaceHeading } from "@/components/research/research-space-heading";

const paths = [
  {
    id: "global-economy",
    title: "Global Economy",
    description: "Start with the forces that connect markets across borders.",
    icon: Globe2,
    topics: ["Growth and demand", "Inflation and interest rates", "Trade and currencies"],
  },
  {
    id: "countries",
    title: "Explore Countries",
    description: "Start with one country and consider what shapes its economy.",
    icon: MapPin,
    topics: ["Economic activity", "People and employment", "Trade and key industries"],
  },
];

export default function EconomyPage() {
  return (
    <>
      <ResearchSpaceHeading title="Economy" description="Explore the forces that shape countries, industries and businesses." />
      <nav aria-label="Economy exploration paths" className="grid gap-3 sm:grid-cols-2">
        {paths.map(({ id, title, description, icon: Icon }) => (
          <a key={id} href={`#${id}`} className="group flex items-start gap-4 rounded-2xl bg-card p-5 hover:bg-surface-hover motion-safe:transition-colors">
            <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-surface-raised text-link">
              <Icon size={20} strokeWidth={1.65} aria-hidden="true" />
            </span>
            <span className="min-w-0 flex-1">
              <span className="block font-semibold">{title}</span>
              <span className="mt-1 block text-sm text-muted">{description}</span>
            </span>
            <ArrowDown size={16} className="mt-0.5 shrink-0 text-dim group-hover:text-link" aria-hidden="true" />
          </a>
        ))}
      </nav>
      <div className="grid gap-8 sm:grid-cols-2">
        {paths.map(({ id, title, topics }) => (
          <section key={id} id={id} aria-labelledby={`${id}-heading`} className="scroll-mt-5">
            <h2 id={`${id}-heading`} className="text-lg font-semibold">{title}</h2>
            <ul className="mt-3 space-y-2 pl-4 text-sm leading-relaxed text-muted marker:text-link list-disc">
              {topics.map((topic) => <li key={topic}>{topic}</li>)}
            </ul>
            {id === "countries" && <div className="mt-4"><EconomyCountries /></div>}
          </section>
        ))}
      </div>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2 text-sm">
        <Link href="/research/industries" className="inline-flex items-center gap-1.5 rounded text-link hover:text-link-hover">
          Explore industries <ArrowRight size={15} aria-hidden="true" />
        </Link>
      </div>
    </>
  );
}
