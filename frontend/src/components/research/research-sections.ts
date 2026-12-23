import { Building2, Factory, Globe2 } from "lucide-react";

export const researchSections = [
  { href: "/research/economy", label: "Economy", description: "Understand the world.", icon: Globe2 },
  { href: "/research/industries", label: "Industries", description: "Understand markets.", icon: Factory },
  { href: "/research/companies", label: "Companies", description: "Understand businesses.", icon: Building2 },
] as const;
