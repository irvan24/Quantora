import { defaultUrlTransform, type Options } from "react-markdown";
import remarkGfm from "remark-gfm";

export const sapioMarkdownOptions: Options = {
  remarkPlugins: [remarkGfm],
  skipHtml: true,
  disallowedElements: ["img"],
  urlTransform(url) {
    const safe = defaultUrlTransform(url);
    return /^(https?:\/\/|mailto:|#)/i.test(safe) ? safe : "";
  },
};
