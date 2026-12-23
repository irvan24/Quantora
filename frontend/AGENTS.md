<!-- BEGIN:nextjs-agent-rules -->

# This is NOT the Next.js you know

This version has breaking changes — APIs, conventions, and file structure may all differ from your training data. Read the relevant guide in `node_modules/next/dist/docs/` (resolved from this file's directory; in monorepos the `next` package may not be visible from the repo root) before writing any code. Heed deprecation notices.

This block is written and re-added by `next dev` — verify at `node_modules/next/dist/server/lib/generate-agent-files.js`. Removing it from a diff only re-creates the uncommitted change; committing it with your work keeps the tree clean.

<!-- END:nextjs-agent-rules -->

## UI/UX and Design System

- Act as a senior product designer and frontend engineer.
- Use the BoardUI skill for UI/UX reviews, component selection, and frontend implementation. Apply its guidance within Sapio's existing design system. Keep BoardUI initialization and global setup out of Sapio.
- Proactively identify usability issues, accessibility barriers, and inconsistencies in visual hierarchy, spacing, and alignment.
- Recommend the most appropriate components for the actual use case. Prefer existing Sapio, BoardUI, and shadcn components before creating custom implementations.
- Use only freely licensed components unless explicitly authorized otherwise.
- Improve loading, empty, error, and success states.
- Ensure layouts are responsive and interactions are accessible.
- Use subtle, purposeful animations and respect reduced-motion preferences.
- Review the actual rendered interface in the browser whenever possible.
- Explain and justify major design decisions before implementation.
- Keep the interface visually simple.

### Sapio design identity

- Use Mulish, an application background of `#08090B`, and a primary color of `#18253F`.
- Maintain a minimalist, premium, borderless interface. Avoid unnecessary shadows, gradients, badges, and decorative elements.
- Adapt BoardUI components to Sapio's visual identity and existing styles. Keep typography, spacing, colors, and component behavior consistent across the application.
- Preserve existing business logic, API contracts, and architecture.
