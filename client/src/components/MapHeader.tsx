import * as Dropdown from '@radix-ui/react-dropdown-menu'
import { Check, ChevronDown, CircleAlert, Copy, MoreHorizontal, Pencil, Trash2 } from 'lucide-react'
import { useRef, useState } from 'react'
import { useReviews } from '../api/reviews'
import { cn } from '../lib/cn'
import { dateTime, shortDate } from '../lib/dates'
import type { MapDetail } from '../lib/model'
import { detailScore, ScoreBadge } from './Score'
import { Button } from './ui/button'
import { Hint } from './ui/hint'

const menu = 'z-50 min-w-56 rounded-panel border border-rule bg-surface p-1 text-[13px] shadow-[0_8px_24px_rgba(31,41,51,0.10)]'
const item = 'flex cursor-default items-center gap-3 rounded-[4px] px-2.5 py-1.5 outline-none data-[highlighted]:bg-hover'

function NameField({ name, onDone }: { name: string; onDone: (name: string) => void }) {
  const [value, setValue] = useState(name)
  const [saving, setSaving] = useState(false)
  const done = useRef(false)
  const finish = (next: string) => {
    if (done.current) return
    done.current = true
    setSaving(true)
    onDone(next)
  }
  return (
    <input autoFocus value={value} maxLength={200} aria-label="Name of the map" readOnly={saving}
           onFocus={e => e.currentTarget.select()} onChange={e => setValue(e.target.value)} onBlur={() => finish(value)}
           onKeyDown={e => { if (e.key === 'Enter') finish(value); else if (e.key === 'Escape') finish(name) }}
           className="w-72 max-w-full rounded-[4px] border border-rule-strong bg-surface px-1 text-[22px] leading-tight font-semibold tracking-[-0.015em] outline-none" />
  )
}

export function MapHeader({ detail, onVersion, canCopy, onCopy, onRename, onDelete }: {
  detail: MapDetail
  onVersion: (versionId: number | null) => void
  canCopy: boolean
  onCopy: () => void
  onRename: (team: string) => Promise<unknown>
  onDelete: () => void
}) {
  useReviews()
  const [notesOpen, setNotesOpen] = useState(false)
  const [renaming, setRenaming] = useState(false)
  const renameAfterMenu = useRef(false)
  async function rename(name: string) {
    const team = name.trim()
    if (team && team !== detail.team) await onRename(team).catch(() => undefined)
    setRenaming(false)
  }
  const latest = detail.versions[detail.versions.length - 1]
  const older = latest && latest.id !== detail.version.id
  const notes = detail.problems.length + detail.warnings.length
  return (
    <div className="px-5 pt-4 pb-3">
      <div className="flex items-start justify-between gap-4">
        <div className="min-w-0">
          <div className="flex min-w-0 flex-wrap items-center gap-x-3 gap-y-1.5">
            {renaming ? <NameField name={detail.team} onDone={name => void rename(name)} />
              : <h1 className="max-w-full truncate text-[22px] leading-tight font-semibold tracking-[-0.015em]">{detail.team}</h1>}
            <ScoreBadge score={detailScore(detail)} />
          </div>
          <p className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-[13px] text-muted">
            <span>{detail.source}</span>
            {detail.versions.length > 1 ? (
              <Dropdown.Root>
                <Dropdown.Trigger asChild>
                  <button className={cn('inline-flex items-center gap-1 rounded-[4px] px-1 hover:bg-hover', older && 'text-warn-ink')}>
                    Version {detail.version.number} of {detail.versions.length} <ChevronDown size={13} />
                  </button>
                </Dropdown.Trigger>
                <Dropdown.Portal>
                  <Dropdown.Content align="start" sideOffset={6} className={menu}>
                    {[...detail.versions].reverse().map(v => (
                      <Dropdown.Item key={v.id} className={item}
                                     onSelect={() => onVersion(v.id === latest.id ? null : v.id)}>
                        <span className="w-3.5">{v.id === detail.version.id && <Check size={14} />}</span>
                        <span className="flex-1">
                          <span className="block font-semibold">Version {v.number}{v.id === latest.id ? ' (latest)' : ''}</span>
                          <span className="block text-[12px] text-muted">{dateTime(v.addedAt)} · {v.filename}</span>
                        </span>
                      </Dropdown.Item>
                    ))}
                  </Dropdown.Content>
                </Dropdown.Portal>
              </Dropdown.Root>
            ) : <span>Version 1</span>}
            <span title={dateTime(detail.version.addedAt)}>Added {shortDate(detail.version.addedAt)}</span>
            {notes > 0 && (
              <button onClick={() => setNotesOpen(o => !o)} aria-expanded={notesOpen}
                      className="inline-flex items-center gap-1 rounded-[4px] px-1 text-warn-ink hover:bg-hover">
                <CircleAlert size={13} /> {notes} {notes === 1 ? 'note' : 'notes'} from the import
              </button>
            )}
          </p>
        </div>
        <div className="flex shrink-0 items-center gap-1.5">
          <Hint text={canCopy ? 'The feedback of all four criteria, in the students’ words, without levels'
            : 'Possible once all four criteria are checked'}>
            <span tabIndex={canCopy ? undefined : 0} aria-label={canCopy ? undefined : 'Copy feedback: possible once all four criteria are checked'}
                  className="inline-flex rounded-control">
              <Button variant="primary" onClick={onCopy} disabled={!canCopy}><Copy size={14} /> Copy feedback</Button>
            </span>
          </Hint>
          <Dropdown.Root>
            <Dropdown.Trigger asChild>
              <button className="inline-flex h-8 w-8 items-center justify-center rounded-control text-muted hover:bg-hover" aria-label="More">
                <MoreHorizontal size={16} />
              </button>
            </Dropdown.Trigger>
            <Dropdown.Portal>
              <Dropdown.Content align="end" sideOffset={6} className={menu} onCloseAutoFocus={e => {
                if (!renameAfterMenu.current) return
                renameAfterMenu.current = false
                e.preventDefault()
                setRenaming(true)
              }}>
                <Dropdown.Item className={item} onSelect={() => { renameAfterMenu.current = true }}>
                  <Pencil size={14} /> Rename this map…
                </Dropdown.Item>
                <Dropdown.Item className={cn(item, 'text-danger')} onSelect={onDelete}>
                  <Trash2 size={14} /> Delete this map…
                </Dropdown.Item>
              </Dropdown.Content>
            </Dropdown.Portal>
          </Dropdown.Root>
        </div>
      </div>
      {older && (
        <p className="mt-2 text-[12.5px] text-warn-ink">
          This is an older version. <button className="font-semibold underline underline-offset-2" onClick={() => onVersion(null)}>Show the latest</button>
        </p>
      )}
      {notesOpen && (
        <ul className="mt-2 space-y-1 rounded-control border border-rule bg-surface px-3 py-2 text-[12.5px] leading-snug">
          {detail.problems.map((p, i) => <li key={`p${i}`} className="text-warn-ink">Holds the check back: {p}</li>)}
          {detail.warnings.map((w, i) => <li key={`w${i}`}>{w}</li>)}
        </ul>
      )}
    </div>
  )
}
