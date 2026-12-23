import { RefreshCw } from "lucide-react";
import { Button } from "@/components/ui/button";

/** Full-page failure with a retry, for a screen whose main data could not load. */
export function ErrorState({
  title,
  message,
  onRetry,
  width = "max-w-[1120px]",
}: {
  title: string;
  message: string;
  onRetry: () => void;
  width?: string;
}) {
  return (
    <div className={`mx-auto flex w-full ${width} flex-col items-center gap-4 px-4 py-24 text-center sm:px-10`}>
      <h1 className="text-[22px] font-normal tracking-[-0.01em] text-foreground">{title}</h1>
      <p className="max-w-md text-[14.5px] leading-relaxed text-muted">{message}</p>
      <Button variant="quiet" onClick={onRetry} className="flex h-[38px] items-center gap-2 px-4 text-[13.5px]">
        <RefreshCw size={14} strokeWidth={1.9} />
        Try again
      </Button>
    </div>
  );
}
