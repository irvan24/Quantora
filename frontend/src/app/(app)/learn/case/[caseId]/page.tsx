import Link from "next/link";
import { notFound } from "next/navigation";
import Markdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { loadStudioCase } from "@/lib/studio-content";
import styles from "@/components/learn/compounding-reader.module.css";

export default async function StudioCasePage({ params }: { params: Promise<{ caseId: string }> }) {
  const { caseId } = await params;
  const study = await loadStudioCase(caseId);
  if (!study) notFound();
  return <article className={styles.article}>
    <Link href="/learn">Back to Learn</Link>
    <h1>{study.title}</h1>
    <Markdown remarkPlugins={[remarkGfm]}>{study.markdown}</Markdown>
  </article>;
}
