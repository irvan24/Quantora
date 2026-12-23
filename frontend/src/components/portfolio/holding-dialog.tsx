"use client";

import { FormEvent, useEffect, useRef, useState } from "react";
import { X } from "lucide-react";
import { CompanyMark } from "@/components/company/company-identity";
import { tallFieldClass } from "@/components/ui/field";
import { getInstrument, searchInstruments, type InstrumentMatch } from "@/lib/instruments";
import {
  addHolding,
  formatMoney,
  holdingName,
  removeHolding,
  updateHolding,
  type Holding,
} from "@/lib/portfolio";

export type DialogMode = { kind: "add" } | { kind: "edit"; holding: Holding };

type Choice = {
  symbol: string;
  name: string;
  currency: string | null;
  price: number | null;
};

const SEARCH_DEBOUNCE_MS = 250;
const MIN_QUERY_LENGTH = 2;


export function HoldingDialog({
  mode,
  ownedSymbols,
  onClose,
  onSaved,
}: {
  mode: DialogMode;
  ownedSymbols: Set<string>;
  onClose: () => void;
  onSaved: (message: string) => void;
}) {
  const editing = mode.kind === "edit" ? mode.holding : null;
  const [pick, setPick] = useState<Choice | null>(
    editing
      ? { symbol: editing.symbol, name: holdingName(editing), currency: editing.currency, price: editing.price }
      : null,
  );
  const [query, setQuery] = useState("");
  const [matches, setMatches] = useState<InstrumentMatch[]>([]);
  const [searching, setSearching] = useState(false);
  const [searchError, setSearchError] = useState<string | null>(null);
  const [shares, setShares] = useState(editing ? String(editing.shares) : "");
  const [price, setPrice] = useState(editing ? String(editing.averagePrice) : "");
  const [purchaseDate, setPurchaseDate] = useState(editing?.purchaseDate ?? "");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [confirmRemove, setConfirmRemove] = useState(false);
  const timer = useRef<number | null>(null);
  const controller = useRef<AbortController | null>(null);
  const searchRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    function onKey(event: KeyboardEvent) {
      if (event.key === "Escape") {
        onClose();
      }
    }
    window.addEventListener("keydown", onKey);
    return () => {
      window.removeEventListener("keydown", onKey);
      if (timer.current) {
        window.clearTimeout(timer.current);
      }
      controller.current?.abort();
    };
  }, [onClose]);

  function onQuery(value: string) {
    setQuery(value);
    setSearchError(null);
    if (timer.current) {
      window.clearTimeout(timer.current);
    }
    controller.current?.abort();
    const q = value.trim();
    if (q.length < MIN_QUERY_LENGTH) {
      setMatches([]);
      setSearching(false);
      return;
    }
    setSearching(true);
    timer.current = window.setTimeout(async () => {
      const next = new AbortController();
      controller.current = next;
      try {
        const found = await searchInstruments(q, next.signal);
        if (!next.signal.aborted) {
          setMatches(found.slice(0, 6));
        }
      } catch (err) {
        if (!next.signal.aborted && !(err instanceof DOMException && err.name === "AbortError")) {
          setMatches([]);
          setSearchError(err instanceof Error ? err.message : "Search failed.");
        }
      } finally {
        if (!next.signal.aborted) {
          setSearching(false);
        }
      }
    }, SEARCH_DEBOUNCE_MS);
  }

  async function choose(match: InstrumentMatch) {
    setPick({ symbol: match.symbol, name: match.name, currency: match.currency, price: null });
    setQuery("");
    setMatches([]);
    try {
      const company = await getInstrument(match.symbol);
      setPick((current) =>
        current && current.symbol === match.symbol
          ? {
              symbol: company.symbol || match.symbol,
              name: company.name || match.name,
              currency: company.currency ?? match.currency,
              price: company.quote?.price ?? null,
            }
          : current,
      );
    } catch {
      // The quote is only a preview; the server validates the symbol on save.
    }
  }

  const sharesValue = parseAmount(shares);
  const priceValue = parseAmount(price);
  const valid = Boolean(pick) && sharesValue != null && sharesValue > 0 && priceValue != null && priceValue > 0;
  const currency = pick?.currency ?? null;
  const today = new Date().toISOString().slice(0, 10);

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (!pick || !valid) {
      return;
    }
    setSaving(true);
    setError(null);
    const input = { shares: normalize(shares), averagePrice: normalize(price), purchaseDate: purchaseDate || null };
    try {
      if (editing) {
        await updateHolding(editing.id, input);
        onSaved(`${pick.name} updated`);
      } else {
        const owned = ownedSymbols.has(pick.symbol.toUpperCase());
        await addHolding(pick.symbol, input);
        onSaved(owned ? `${pick.name} position updated` : `${pick.name} added to your portfolio`);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save this holding.");
      setSaving(false);
    }
  }

  async function onRemove() {
    if (!editing) {
      return;
    }
    setSaving(true);
    setError(null);
    try {
      await removeHolding(editing.id);
      onSaved(`${holdingName(editing)} removed from your portfolio`);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not remove this holding.");
      setSaving(false);
    }
  }

  let preview = "";
  if (pick && valid && sharesValue != null && priceValue != null) {
    const cost = formatMoney(sharesValue * priceValue, currency);
    const current = pick.price != null ? formatMoney(sharesValue * pick.price, currency) : null;
    preview = current ? `Cost basis ${cost} · ${current} at the latest price` : `Cost basis ${cost}`;
  } else if (pick?.price != null) {
    preview = `Latest price ${formatMoney(pick.price, currency)} · may be delayed`;
  }

  return (
    <div
      className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-[rgba(5,6,7,0.72)] px-4 pb-6 pt-[10vh]"
      onMouseDown={onClose}
    >
      <form
        role="dialog"
        aria-modal="true"
        aria-label={editing ? "Edit holding" : "Add holding"}
        onMouseDown={(event) => event.stopPropagation()}
        onSubmit={onSubmit}
        className="w-full max-w-[460px] rounded-2xl border border-edge bg-card px-6 pb-5 pt-6 shadow-[0_32px_72px_rgba(0,0,0,0.6)] sapio-light:shadow-sm"
      >
        <div className="flex items-start justify-between gap-4">
          <div>
            <h2 className="text-[19px] font-medium tracking-[-0.01em] text-foreground">
              {editing ? "Edit holding" : "Add holding"}
            </h2>
            <p className="mt-1 text-[13px] text-dim">
              {editing ? "Update the position you recorded." : "Enter a position you already own. This is a personal record, not a trade."}
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="flex h-[30px] w-[30px] items-center justify-center rounded-lg text-soft hover:bg-hairline hover:text-foreground"
          >
            <X size={14} strokeWidth={2.2} />
          </button>
        </div>

        <div className="mt-5 flex flex-col gap-4">
          {error ? <p className="text-[13px] text-danger-text">{error}</p> : null}

          <div className="relative flex flex-col gap-[7px]">
            <span className="text-[12.5px] text-muted">Company</span>
            {pick ? (
              <div className="flex h-11 items-center gap-2.5 rounded-[10px] border border-edge bg-surface-inset pl-2.5 pr-2">
                <CompanyMark symbol={pick.symbol} name={pick.name} size={26} />
                <span className="min-w-0 truncate text-[14.5px] text-foreground">{pick.name}</span>
                <span className="text-[12px] font-semibold text-subtle">{pick.symbol}</span>
                {!editing ? (
                  <button
                    type="button"
                    onClick={() => {
                      setPick(null);
                      window.setTimeout(() => searchRef.current?.focus(), 0);
                    }}
                    className="ml-auto h-7 rounded-[7px] px-2.5 text-[12.5px] text-dim hover:bg-hairline hover:text-foreground"
                  >
                    Change
                  </button>
                ) : null}
              </div>
            ) : (
              <input
                ref={searchRef}
                autoFocus
                type="text"
                value={query}
                onChange={(event) => onQuery(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === "Enter") {
                    event.preventDefault();
                    if (matches[0]) {
                      void choose(matches[0]);
                    }
                  }
                }}
                placeholder="Search a company or ticker"
                aria-label="Search a company or ticker"
                className={tallFieldClass}
              />
            )}
            {!pick && query.trim() ? (
              <div className="absolute left-0 right-0 top-[calc(100%+6px)] z-10 rounded-xl border border-edge bg-surface-raised p-[5px] shadow-[0_18px_40px_rgba(0,0,0,0.5)] sapio-light:shadow-sm">
                {searching && matches.length === 0 ? (
                  <p className="px-2.5 py-2 text-[13px] text-dim">Searching…</p>
                ) : searchError ? (
                  <p className="px-2.5 py-2 text-[13px] text-danger-text">{searchError}</p>
                ) : matches.length === 0 ? (
                  <p className="px-2.5 py-2 text-[13px] text-dim">No matching company.</p>
                ) : (
                  matches.map((match) => (
                    <button
                      key={`${match.symbol}-${match.exchange ?? ""}`}
                      type="button"
                      onMouseDown={(event) => {
                        event.preventDefault();
                        void choose(match);
                      }}
                      className="flex w-full items-center gap-2.5 rounded-lg px-2.5 py-2 text-left hover:bg-tooltip"
                    >
                      <span className="flex h-[26px] w-[26px] shrink-0 items-center justify-center rounded-[7px] bg-surface-hover text-[12px] font-semibold text-secondary">
                        {match.name[0]?.toUpperCase()}
                      </span>
                      <span className="min-w-0 truncate text-[14px] text-foreground">{match.name}</span>
                      <span className="text-[12px] font-semibold text-subtle">{match.symbol}</span>
                      <span className="ml-auto shrink-0 text-[12px] text-soft">
                        {ownedSymbols.has(match.symbol.toUpperCase()) ? "Already owned · adds to position" : match.exchange}
                      </span>
                    </button>
                  ))
                )}
              </div>
            ) : null}
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <label className="flex flex-col gap-[7px]">
              <span className="text-[12.5px] text-muted">Number of shares</span>
              <input
                type="text"
                inputMode="decimal"
                value={shares}
                onChange={(event) => setShares(event.target.value)}
                placeholder="0"
                className={tallFieldClass}
              />
            </label>
            <label className="flex flex-col gap-[7px]">
              <span className="text-[12.5px] text-muted">
                Average purchase price{currency ? <span className="text-faint"> · {currency}</span> : null}
              </span>
              <input
                type="text"
                inputMode="decimal"
                value={price}
                onChange={(event) => setPrice(event.target.value)}
                placeholder="0.00"
                className={tallFieldClass}
              />
            </label>
          </div>

          <label className="flex flex-col gap-[7px]">
            <span className="text-[12.5px] text-muted">
              Purchase date <span className="text-faint">· optional</span>
            </span>
            <input
              type="date"
              value={purchaseDate}
              max={today}
              onChange={(event) => setPurchaseDate(event.target.value)}
              className={tallFieldClass}
            />
          </label>

          <p className="min-h-[18px] text-[12.5px] text-soft">{preview}</p>
        </div>

        <div className="mt-2 flex flex-wrap items-center justify-end gap-2">
          {editing ? (
            confirmRemove ? (
              <button
                type="button"
                disabled={saving}
                onClick={onRemove}
                className="mr-auto h-10 rounded-[10px] bg-danger-fill px-4 text-[14px] font-semibold text-white hover:bg-danger-hover disabled:opacity-60"
              >
                Confirm remove
              </button>
            ) : (
              <button
                type="button"
                onClick={() => setConfirmRemove(true)}
                className="mr-auto h-10 rounded-[10px] px-2 text-[14px] font-medium text-danger-text hover:text-foreground"
              >
                Remove holding
              </button>
            )
          ) : null}
          <button
            type="button"
            onClick={onClose}
            className="h-10 rounded-[10px] border border-edge px-4 text-[14px] font-medium text-secondary hover:bg-hairline hover:text-foreground"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={!valid || saving}
            className="h-10 rounded-[10px] bg-link px-[18px] text-[14px] font-semibold text-on-link hover:bg-link-hover disabled:cursor-not-allowed disabled:bg-tooltip disabled:text-faint"
          >
            {saving ? "Saving…" : editing ? "Save changes" : "Add holding"}
          </button>
        </div>
      </form>
    </div>
  );
}

function normalize(value: string) {
  return value.replace(/[\s,]/g, "");
}

function parseAmount(value: string) {
  const cleaned = normalize(value);
  if (!/^\d+(\.\d+)?$/.test(cleaned)) {
    return null;
  }
  const parsed = Number(cleaned);
  return Number.isFinite(parsed) ? parsed : null;
}
