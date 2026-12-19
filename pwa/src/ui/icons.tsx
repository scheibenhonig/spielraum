/** tab icons as SVG: the same size and weight on every phone (the text symbols differ a lot between fonts) */
export const NAV_PATHS = [
  <><circle cx="12" cy="12" r="8" /><path d="M12 4a8 8 0 0 1 8 8" stroke-width="3.2" /></>,
  <><path d="M19.5 9A8 8 0 0 0 5 7.5" /><path d="M4.5 15A8 8 0 0 0 19 16.5" /><path d="M5 3.5v4h4M19 20.5v-4h-4" /></>,
  <><path d="M12 4a8 8 0 1 0 8 8h-8z" /><path d="M15 3.6A8 8 0 0 1 20.4 9H15z" /></>,
  <><path d="M5 7h14M5 12h14M5 17h9" /></>,
  <><path d="M6.5 9h11l-.9 9.2a2 2 0 0 1-2 1.8H9.4a2 2 0 0 1-2-1.8z" /><path d="M8.5 9V7.5a1.5 1.5 0 0 1 1.5-1.5h4a1.5 1.5 0 0 1 1.5 1.5V9" /><path d="M10.5 13.5h3" /></>,
]
export const NavIcon = ({ i }: { i: number }) => (
  <svg class="ic" viewBox="0 0 24 24" width="22" height="22" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">{NAV_PATHS[i]}</svg>)

