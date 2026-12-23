"use client";

/*
 * Accordion and determinate Progress Bar adapted from BoardUI.
 * Copyright (c) 2026 Mertcan Dundar Esmergul (BoardUI)
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

import cx from "clsx";
import { ChevronDown, type LucideIcon } from "lucide-react";
import type { ReactNode } from "react";
import {
  Button as AriaButton,
  Disclosure as AriaDisclosure,
  DisclosureGroup as AriaDisclosureGroup,
  DisclosurePanel as AriaDisclosurePanel,
  Heading as AriaHeading,
  ProgressBar as AriaProgressBar,
  type DisclosureGroupProps,
  type DisclosureProps,
  type ProgressBarProps,
} from "react-aria-components";

const EASE = "ease-[cubic-bezier(0.22,1,0.36,1)]";

export function Accordion(props: Omit<DisclosureGroupProps, "className">) {
  return <AriaDisclosureGroup {...props} className="flex flex-col gap-2" />;
}

export function AccordionItem({ title, description, summary, icon: Icon, children, ...props }: Omit<DisclosureProps, "children" | "className"> & {
  title: ReactNode;
  description: string;
  summary: ReactNode;
  icon: LucideIcon;
  children: ReactNode;
}) {
  return (
    <AriaDisclosure {...props} className="group/item rounded-xl border border-edge bg-card">
      <AriaHeading level={3} className="flex">
        <AriaButton
          slot="trigger"
          className={({ isFocusVisible }) => cx(
            "group/trigger flex w-full cursor-pointer items-start gap-3 rounded-xl px-3 py-3.5 text-start outline-none hover:bg-hairline sm:items-center sm:px-4",
            isFocusVisible && "ring-2 ring-inset ring-link"
          )}
        >
          <Icon className="mt-1 size-4 shrink-0 text-muted sm:mt-0" aria-hidden />
          <span className="flex min-w-0 flex-1 flex-col gap-2 sm:flex-row sm:items-center sm:justify-between sm:gap-5">
            <span className="flex min-w-0 flex-col gap-1">
              <span className="text-sm font-semibold text-foreground sm:text-base">{title}</span>
              <span className="text-sm leading-5 text-muted">{description}</span>
            </span>
            {summary}
          </span>
          <ChevronDown
            aria-hidden
            className={cx(
              "mt-0.5 size-4 shrink-0 text-muted transition-[rotate,color] duration-300 motion-reduce:transition-none sm:mt-0",
              "group-hover/trigger:text-foreground group-data-[expanded]/item:rotate-180 group-data-[expanded]/item:text-foreground",
              EASE
            )}
          />
        </AriaButton>
      </AriaHeading>
      <AriaDisclosurePanel
        className={cx("h-(--disclosure-panel-height) overflow-clip transition-[height] duration-300 motion-reduce:transition-none", EASE)}
      >
        <div className={cx(
          "opacity-0 transition-[opacity,translate] duration-300 motion-reduce:transition-none",
          "motion-safe:-translate-y-1 group-data-[expanded]/item:translate-y-0 group-data-[expanded]/item:opacity-100",
          EASE
        )}>
          {children}
        </div>
      </AriaDisclosurePanel>
    </AriaDisclosure>
  );
}

export function ProgressBar(props: Pick<ProgressBarProps, "value" | "maxValue" | "aria-label" | "valueLabel">) {
  return (
    <AriaProgressBar {...props} className="flex w-full flex-col gap-1.5">
      {({ percentage = 0 }) => (
        <div className="relative h-1.5 w-full rounded-full bg-line-strong text-link">
          <span className="absolute inset-0 overflow-hidden rounded-full">
            <span
              className={cx("absolute inset-0 rounded-full bg-current transition-[translate] duration-500 motion-reduce:transition-none", EASE)}
              style={{ translate: `${Math.min(100, Math.max(0, percentage)) - 100}% 0` }}
            />
          </span>
        </div>
      )}
    </AriaProgressBar>
  );
}
