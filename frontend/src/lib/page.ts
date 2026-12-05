/** Paged list returned by the API (`PageResponse` on the backend). */
export type Page<T> = {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  hasNext: boolean;
};

export function pageQuery(page: number, size?: number) {
  const params = new URLSearchParams({ page: String(page) });
  if (size != null) {
    params.set("size", String(size));
  }
  return params;
}

/** Appends the next page to what is already shown. */
export function appendPage<T>(current: Page<T> | undefined, next: Page<T>): Page<T> {
  return current ? { ...next, items: [...current.items, ...next.items] } : next;
}
