import { defaultUrlTransform, type Options } from "react-markdown";
import remarkGfm from "remark-gfm";

export function normalizeSapioMarkdown(source: string): string {
  let text = source.replace(/\r\n/g, "\n");
  text = text.replace(/\*\*\s*([^*\n]+?)\s*\*\*/g, "**$1**");
  const lines = text.split("\n");
  const structured = lines.some((line) => /^(?:#{1,6}\s|[-*+]\s|\d+[.)]\s|>\s|\|.+\|)/.test(line.trim()));
  if (structured) return text;
  if (!/\s[-*+]\s+\S/.test(text) && !/(?:^|\s)#{1,6}\s+\S/.test(text)) return text;
  text = text.replace(/(?:^|\s)(#{1,6}\s+\S[^\n]*)/g, "\n\n$1");
  text = text.replace(/(\*\*[^*\n]+\*\*)\s+[-*+]\s+/g, "$1\n- ");
  text = text.replace(/([.!?:"”])\s+[-*+]\s+(?=\S)/g, "$1\n- ");
  text = text.replace(/([^\n])[ \t]+(\*\*[^*\n]+\*\*)[ \t]*(?=\n[-*+] )/g, "$1\n\n$2");
  return text.replace(/^\n+/, "");
}

export const sapioMarkdownOptions: Options = {
  remarkPlugins: [remarkGfm],
  skipHtml: true,
  disallowedElements: ["img"],
  urlTransform(url) {
    const safe = defaultUrlTransform(url);
    return /^(https?:\/\/|mailto:|#)/i.test(safe) ? safe : "";
  },
};
