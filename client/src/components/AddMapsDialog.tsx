import * as Dialog from '@radix-ui/react-dialog'
import { CircleAlert, CircleCheck, FileSpreadsheet, Loader, Upload, X } from 'lucide-react'
import { useEffect, useRef, useState, type DragEvent } from 'react'
import { isFailure, messageOf } from '../api/client'
import { cancelImport, confirmImport, previewImport, startImport } from '../api/generated/sdk.gen'
import type { ImportResult } from '../api/generated/types.gen'
import { cn } from '../lib/cn'
import type { ImportFile, ImportPreview } from '../lib/model'
import { Button } from './ui/button'

const MAX_FILES = 40
const MAX_FILE = 10 * 1024 * 1024
const MAX_TOTAL = 100 * 1024 * 1024
const EXPIRED = 'This import has expired. Add the files again.'

const isMapFile = (f: File) => /\.(csv|xlsx)$/i.test(f.name)
const plural = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`

function found(f: ImportFile): string {
  return [plural(f.phases, 'phase', 'phases'), f.groups ? plural(f.groups, 'user group', 'user groups') : null,
    plural(f.layers, 'row', 'rows')].filter(Boolean).join(' · ')
}

function fate(f: ImportFile, duplicate: boolean): { text: string; tone: 'new' | 'version' | 'same' | 'error' } {
  if (f.error) return { text: f.error, tone: 'error' }
  if (f.unchanged) return { text: `Same as the latest version of ${f.existingMap?.team ?? 'this map'}: it won’t be added again.`, tone: 'same' }
  if (f.existingMap) return { text: `New version of ${f.existingMap.team}`, tone: 'version' }
  if (duplicate) return { text: 'Another file has the same name: the later one becomes a new version of it.', tone: 'version' }
  return { text: 'New map', tone: 'new' }
}

export function AddMapsDialog({ open, onClose, sources, defaultSource, onAdded }: {
  open: boolean
  onClose: () => void
  sources: string[]
  defaultSource: string | null
  onAdded: (result: ImportResult, source: string) => void
}) {
  const [source, setSource] = useState(defaultSource ?? '')
  const [preview, setPreview] = useState<ImportPreview | null>(null)
  const [teams, setTeams] = useState<Record<string, string>>({})
  const [include, setInclude] = useState<Record<string, boolean>>({})
  const [busy, setBusy] = useState<'reading' | 'saving' | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notes, setNotes] = useState<string[]>([])
  const [dragging, setDragging] = useState(false)
  const input = useRef<HTMLInputElement>(null)
  const asked = useRef(0)

  useEffect(() => {
    if (!open) return
    setSource(defaultSource ?? '')
    setPreview(null); setTeams({}); setInclude({}); setBusy(null); setError(null); setNotes([])
  }, [open, defaultSource])

  useEffect(() => {
    if (!preview) return
    const id = preview.importId
    const n = ++asked.current
    const timer = setTimeout(() => {
      previewImport({ path: { importId: id }, body: { source, files: choices(preview) }, throwOnError: true })
        .then(({ data }) => { if (n === asked.current) setPreview(p => (p && p.importId === id ? { ...p, files: data.files } : p)) })
        .catch((e: unknown) => { if (n === asked.current) setError(isFailure(e) && e.status === 404 ? EXPIRED : messageOf(e)) })
    }, 400)
    return () => clearTimeout(timer)
  }, [source, teams])

  const teamOf = (f: ImportFile) => teams[f.fileId] ?? f.team ?? ''
  const choices = (p: ImportPreview) => p.files.map(f => ({ fileId: f.fileId, team: teamOf(f), include: included(f) }))
  const included = (f: ImportFile) => !f.error && !f.unchanged && (include[f.fileId] ?? true)

  async function read(files: File[]) {
    setError(null)
    const skipped: string[] = []
    const picked = files.filter(f => {
      if (!isMapFile(f)) { skipped.push(`${f.name}: not a CSV or Excel file`); return false }
      if (f.size > MAX_FILE) { skipped.push(`${f.name}: larger than 10 MB`); return false }
      return true
    })
    setNotes(skipped)
    if (picked.length === 0) { setError(skipped.length ? 'None of these files can be added.' : null); return }
    if (picked.length > MAX_FILES) { setError(`Add at most ${MAX_FILES} files at once, then the rest in a second round.`); return }
    if (picked.reduce((s, f) => s + f.size, 0) > MAX_TOTAL) { setError('These files are larger than 100 MB together. Add fewer at once.'); return }
    setBusy('reading')
    try {
      const { data } = await startImport({ body: { files: picked, source }, throwOnError: true })
      setPreview(data)
    } catch (e) {
      setError(messageOf(e))
    } finally {
      setBusy(null)
    }
  }

  async function add() {
    if (!preview) return
    setBusy('saving')
    setError(null)
    try {
      const { data } = await confirmImport({ path: { importId: preview.importId }, body: { source, files: choices(preview) },
        throwOnError: true })
      onAdded(data, source.trim() || 'Unsorted')
      onClose()
    } catch (e) {
      if (isFailure(e) && e.status === 404) { setPreview(null); setError(EXPIRED) } else setError(messageOf(e))
    } finally {
      setBusy(null)
    }
  }

  function close() {
    if (preview && busy !== 'saving') void cancelImport({ path: { importId: preview.importId } }).catch(() => undefined)
    onClose()
  }

  function startOver() {
    if (preview) void cancelImport({ path: { importId: preview.importId } }).catch(() => undefined)
    setPreview(null); setTeams({}); setInclude({}); setError(null); setNotes([])
  }

  const drop = (e: DragEvent) => { e.preventDefault(); setDragging(false); if (!busy) void read([...e.dataTransfer.files]) }
  const files = preview?.files ?? []
  const chosen = files.filter(included)
  const names = chosen.map(f => teamOf(f).trim().toLowerCase())
  const duplicate = (f: ImportFile) => included(f) && names.indexOf(teamOf(f).trim().toLowerCase()) !== chosen.indexOf(f)
  const newMaps = chosen.filter(f => !f.existingMap && !duplicate(f)).length

  return (
    <Dialog.Root open={open} onOpenChange={o => { if (!o) close() }}>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 z-40 bg-ink/25" />
        <Dialog.Content aria-describedby="add-maps-description"
          className="fixed top-1/2 left-1/2 z-50 flex max-h-[calc(100vh-48px)] w-[640px] max-w-[calc(100vw-32px)] -translate-x-1/2 -translate-y-1/2 flex-col rounded-panel border border-rule bg-surface shadow-[0_16px_48px_rgba(31,41,51,0.16)] outline-none">
          <div className="flex items-start justify-between px-6 pt-5">
            <div>
              <Dialog.Title className="text-[17px] font-semibold tracking-[-0.01em]">Add maps</Dialog.Title>
              <p id="add-maps-description" className="mt-1 text-[13px] text-muted">
                FigJam tables exported as CSV, or Excel files. The check starts as soon as you add them.
              </p>
            </div>
            <Dialog.Close className="rounded-control p-1 text-muted hover:bg-hover" aria-label="Close"><X size={16} /></Dialog.Close>
          </div>

          <label className="mx-6 mt-4 block">
            <span className="mb-1 block text-[12px] text-muted">Where are these maps from? For example a course or a workshop</span>
            <input value={source} onChange={e => setSource(e.target.value)} list="known-sources" maxLength={200}
                   placeholder="Unsorted" aria-label="Source"
                   className="h-8 w-full rounded-control border border-rule bg-surface px-2.5 text-[13px] outline-none placeholder:text-faint focus:border-rule-strong" />
            <datalist id="known-sources">{sources.map(s => <option key={s} value={s} />)}</datalist>
          </label>

          {!preview && (
            <div onDragOver={e => { e.preventDefault(); setDragging(true) }} onDragLeave={() => setDragging(false)} onDrop={drop}
                 className={cn('mx-6 mt-4 flex flex-col items-center rounded-panel border border-dashed px-4 py-7 text-center transition-colors',
                   dragging ? 'border-ink bg-hover' : 'border-rule-strong bg-paper')}>
              {busy === 'reading' ? <>
                <Loader size={18} className="animate-spin text-muted" />
                <p className="mt-2 text-[13px]">Reading the files…</p>
              </> : <>
                <Upload size={18} className="text-muted" />
                <p className="mt-2 text-[13px]">Drop files here, or{' '}
                  <button className="font-semibold underline underline-offset-2" onClick={() => input.current?.click()}>choose files</button>
                </p>
                <p className="mt-1 text-[12px] text-faint">Up to {MAX_FILES} files at once</p>
              </>}
              <input ref={input} type="file" multiple accept=".csv,.xlsx" className="sr-only" aria-label="Map files"
                     onChange={e => { void read([...(e.target.files ?? [])]); e.target.value = '' }} />
            </div>
          )}

          {(error || notes.length > 0) && (
            <div className="mx-6 mt-3 space-y-1 text-[12.5px]" role="alert">
              {error && <p className="flex items-center gap-1 text-danger"><CircleAlert size={13} /> {error}</p>}
              {notes.map(n => <p key={n} className="text-warn-ink">Left out: {n}</p>)}
            </div>
          )}

          {preview && (
            <ul className="mx-6 mt-4 min-h-0 flex-1 divide-y divide-rule overflow-y-auto rounded-panel border border-rule">
              {files.map(f => {
                const what = fate(f, duplicate(f))
                return (
                  <li key={f.fileId} className={cn('flex items-start gap-3 px-3.5 py-2.5', !included(f) && 'bg-paper')}>
                    <input type="checkbox" className="mt-1 h-4 w-4 accent-[var(--color-ink)]" checked={included(f)}
                           disabled={Boolean(f.error) || f.unchanged} aria-label={`Add ${teamOf(f) || f.filename}`}
                           onChange={e => setInclude(s => ({ ...s, [f.fileId]: e.target.checked }))} />
                    <FileSpreadsheet size={16} className="mt-1 shrink-0 text-faint" />
                    <div className="min-w-0 flex-1">
                      <div className="flex items-baseline gap-2">
                        {f.error ? <span className="text-[13.5px] font-semibold">{f.filename}</span> : <>
                          <input value={teamOf(f)} aria-label={`Name for ${f.filename}`} maxLength={200} placeholder="Name"
                                 onChange={e => setTeams(s => ({ ...s, [f.fileId]: e.target.value }))}
                                 className="w-44 rounded-[4px] border border-transparent bg-transparent px-1 text-[13.5px] font-semibold outline-none hover:border-rule focus:border-rule-strong focus:bg-surface" />
                          <span className="truncate text-[12px] text-faint">{f.filename}</span>
                        </>}
                      </div>
                      {!f.error && <div className="mt-0.5 px-1 text-[12px] text-muted">{found(f)}</div>}
                      <div className={cn('mt-0.5 px-1 text-[12px]', what.tone === 'error' ? 'text-danger' : what.tone === 'version'
                        ? 'text-connections-ink' : what.tone === 'same' ? 'text-muted' : 'text-tradeoffs-ink')}>{what.text}</div>
                      {f.problems.map(p => (
                        <div key={p} className="mt-1 flex items-start gap-1 px-1 text-[12px] text-warn-ink">
                          <CircleAlert size={13} className="mt-px shrink-0" /> Held back until it’s fixed: {p}
                        </div>
                      ))}
                      {f.warnings.length > 0 && (
                        <ul className="mt-1 space-y-0.5 px-1 text-[12px] text-muted">
                          {f.warnings.slice(0, 2).map(w => <li key={w}>{w}</li>)}
                          {f.warnings.length > 2 && <li>…and {f.warnings.length - 2} more notes, shown with the map.</li>}
                        </ul>
                      )}
                    </div>
                    {included(f) && f.problems.length === 0 && <CircleCheck size={16} className="mt-1 shrink-0 text-tradeoffs-ink" aria-label="Ready" />}
                  </li>
                )
              })}
            </ul>
          )}

          <div className="mt-5 flex items-center justify-between gap-4 border-t border-rule px-6 py-4">
            <span className="text-[12px] text-muted">
              {preview
                ? <>{[newMaps ? plural(newMaps, 'new map', 'new maps') : null,
                  chosen.length - newMaps ? plural(chosen.length - newMaps, 'new version', 'new versions') : null].filter(Boolean).join(', ') || 'Nothing to add'}
                  {' · '}<button className="underline underline-offset-2" onClick={startOver}>Choose other files</button></>
                : 'Maps with a problem are added, but checked only once they’re fixed or you start them.'}
            </span>
            <div className="flex shrink-0 gap-2">
              <Button variant="ghost" onClick={close}>Cancel</Button>
              {preview && (
                <Button variant="primary" onClick={() => void add()} disabled={chosen.length === 0 || busy !== null}>
                  {busy === 'saving' && <Loader size={14} className="animate-spin" />}
                  Add {plural(chosen.length, 'map', 'maps')}
                </Button>
              )}
            </div>
          </div>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  )
}
