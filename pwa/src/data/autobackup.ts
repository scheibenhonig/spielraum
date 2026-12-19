import { openDB } from 'idb'
import { ns } from '../channel'

/**
 * Automatic backup into a folder of the user's choice (File System Access API: Chrome, Edge and other
 * Chromium browsers on desktop and Android). The folder handle is kept in a small IndexedDB of its
 * own; the browser asks for permission again after a restart, which the app shows as a to-do chip.
 */
const DB = ns('spielraum-meta'), STORE = 'handles'
type DirHandle = FileSystemDirectoryHandle & { queryPermission?: (o: object) => Promise<PermissionState>; requestPermission?: (o: object) => Promise<PermissionState> }

const meta = () => openDB(DB, 1, { upgrade(db) { db.createObjectStore(STORE) } })
export const supported = () => typeof (window as unknown as { showDirectoryPicker?: unknown }).showDirectoryPicker === 'function'

export async function chooseFolder(): Promise<DirHandle | null> {
  try {
    const h = await (window as unknown as { showDirectoryPicker: (o: object) => Promise<DirHandle> }).showDirectoryPicker({ id: 'spielraum-backup', mode: 'readwrite' })
    await (await meta()).put(STORE, h, 'backup-folder')
    return h
  } catch { return null }
}
export async function folder(): Promise<DirHandle | null> { try { return ((await (await meta()).get(STORE, 'backup-folder')) as DirHandle | undefined) ?? null } catch { return null } }
export async function forgetFolder() { await (await meta()).delete(STORE, 'backup-folder') }

/** 'granted' | 'prompt' | 'denied' | 'none' (no folder chosen) */
export async function permission(h: DirHandle | null, ask = false): Promise<PermissionState | 'none'> {
  if (!h) return 'none'
  try {
    const cur = (await h.queryPermission?.({ mode: 'readwrite' })) ?? 'granted'
    if (cur === 'granted' || !ask) return cur
    return (await h.requestPermission?.({ mode: 'readwrite' })) ?? cur
  } catch { return 'denied' }
}

/** writes [bytes] as <prefix>-latest.zip and <prefix>-<date>.zip, keeps the last [keep] dated ones */
export async function writeBackup(h: DirHandle, prefix: string, date: string, bytes: Uint8Array, keep = 10): Promise<string> {
  const put = async (name: string) => { const f = await h.getFileHandle(name, { create: true }); const w = await f.createWritable(); await w.write(bytes as BlobPart); await w.close() }
  await put(`${prefix}-latest.zip`)
  const dated = `${prefix}-${date}.zip`
  await put(dated)
  try {
    const names: string[] = []
    for await (const [n] of (h as unknown as { entries(): AsyncIterable<[string, unknown]> }).entries()) if (new RegExp(`^${prefix}-\\d{4}-\\d{2}-\\d{2}\\.zip$`).test(n)) names.push(n)
    names.sort()
    for (const n of names.slice(0, Math.max(0, names.length - keep))) await h.removeEntry(n)
  } catch { /* pruning is best effort */ }
  return dated
}
