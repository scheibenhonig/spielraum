/**
 * Release channel: the normal app, or the beta (built with `vite build --mode beta`, served under /beta/).
 * The beta runs on the same origin as the app, so everything it stores gets its own names: its own
 * databases and settings, never the data of the normal app.
 */
export const BETA = import.meta.env.VITE_CHANNEL === 'beta'
/** storage name in this channel: "spielraum…" becomes "spielraum-beta…" in the beta */
export const ns = (name: string): string => (BETA ? name.replace(/^spielraum/, 'spielraum-beta') : name)
