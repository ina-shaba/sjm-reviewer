import { CircleAlert, CircleCheck, PanelLeftClose, PanelLeftOpen, Search, Trash2 } from 'lucide-react'
import { cn } from '../lib/cn'
import { CRITERIA, type MapSummary } from '../lib/model'
import { LevelChip } from './LevelChip'
import { ScoreText, summaryScore } from './Score'

function StatusLine({ m }: { m: MapSummary }) {
  const s = m.status
  if (s.kind === 'waiting') return <span className="text-faint">Waiting to be checked</span>
  if (s.kind === 'checking') {
    return (
      <span className="flex items-center gap-2 text-muted">
        Checking, {s.done} of 4 done
        <span className="h-1 w-12 overflow-hidden rounded-full bg-rule">
          <span className="block h-full rounded-full bg-ink/60" style={{ width: `${(s.done / 4) * 100}%` }} />
        </span>
      </span>
    )
  }
  if (s.kind === 'problem' || s.kind === 'failed') {
    return <span className="flex items-start gap-1 text-warn-ink"><CircleAlert size={13} className="mt-px shrink-0" />
      <span className="line-clamp-2">{s.kind === 'failed' ? 'The check failed' : s.message}</span></span>
  }
  return (
    <span className="flex items-center gap-1">
      {CRITERIA.map(c => {
        const l = m.levels.find(x => x.criterion === c.id)
        const yours = l?.yours ?? null
        return <LevelChip key={c.id} pen={c.pen} level={yours ?? l?.model} unsure={yours === null && l?.unsure}
                          title={`${c.name}: ${yours !== null ? 'your level' : 'model'}`} />
      })}
      <ScoreText score={summaryScore(m)} />
    </span>
  )
}

export function initials(name: string) {
  const words = name.split(/\s+/).filter(Boolean)
  const caps = name.match(/[A-Z]/g) ?? []
  const two = words.length > 1 ? words[0][0] + words[1][0] : caps.length > 1 ? caps[0] + caps[1] : name.slice(0, 2)
  return two.toUpperCase()
}

function StatusMark({ m }: { m: MapSummary }) {
  if (m.reviewed) return <CircleCheck size={11} className="text-ink" aria-label="Reviewed" />
  if (m.status.kind === 'problem' || m.status.kind === 'failed') return <CircleAlert size={11} className="text-warn-ink" aria-label="Problem" />
  if (m.status.kind !== 'checked') return <span className="h-1.5 w-1.5 rounded-full bg-faint" aria-label="Not checked yet" />
  return null
}

function Rail({ maps, selected, onSelect, onToggle }: {
  maps: MapSummary[]; selected: number | null; onSelect: (id: number) => void; onToggle: () => void
}) {
  return (
    <nav className="flex w-[56px] shrink-0 flex-col items-center border-r border-rule bg-surface" aria-label="Maps">
      <button onClick={onToggle} title="Show the list" aria-label="Show the list"
              className="mt-3 mb-2 inline-flex h-8 w-8 items-center justify-center rounded-control text-muted hover:bg-hover">
        <PanelLeftOpen size={16} />
      </button>
      <ul className="flex min-h-0 flex-1 flex-col items-center gap-1 overflow-y-auto pb-3">
        {maps.map(m => (
          <li key={m.id}>
            <button onClick={() => onSelect(m.id)} aria-current={selected === m.id} title={m.team} aria-label={m.team}
                    className={cn('relative inline-flex h-9 w-9 items-center justify-center rounded-control text-[12px] font-semibold transition-colors',
                      selected === m.id ? 'bg-ink text-white' : 'bg-paper text-ink hover:bg-hover')}>
              {initials(m.team)}
              <span className="absolute -right-0.5 -bottom-0.5 flex items-center justify-center rounded-full bg-surface p-px">
                <StatusMark m={m} />
              </span>
            </button>
          </li>
        ))}
      </ul>
    </nav>
  )
}

export function MapList({ maps, selected, onSelect, onDelete, query, onQuery, folded, onToggle, loading }: {
  maps: MapSummary[]
  selected: number | null
  onSelect: (id: number) => void
  onDelete: (m: MapSummary) => void
  query: string
  onQuery: (q: string) => void
  folded: boolean
  onToggle: () => void
  loading: boolean
}) {
  if (folded) return <Rail maps={maps} selected={selected} onSelect={onSelect} onToggle={onToggle} />
  return (
    <nav className="flex w-[248px] shrink-0 flex-col border-r border-rule bg-surface" aria-label="Maps">
      <div className="mx-3 mt-3 mb-2 flex items-center gap-1.5">
        <label className="relative block flex-1">
          <Search size={14} className="pointer-events-none absolute top-1/2 left-2.5 -translate-y-1/2 text-faint" />
          <input value={query} onChange={e => onQuery(e.target.value)} placeholder="Find a map" aria-label="Find a map"
                 className="h-8 w-full rounded-control border border-rule bg-paper pr-2 pl-8 text-[13px] outline-none placeholder:text-faint focus:border-rule-strong" />
        </label>
        <button onClick={onToggle} title="Fold the list" aria-label="Fold the list"
                className="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-control text-muted hover:bg-hover">
          <PanelLeftClose size={16} />
        </button>
      </div>
      <ul className="min-h-0 flex-1 overflow-y-auto pb-3">
        {loading && maps.length === 0 && [0, 1, 2].map(i => (
          <li key={i} className="px-4 py-3"><span className="block h-3.5 w-28 animate-pulse rounded bg-hover" />
            <span className="mt-2 block h-3 w-20 animate-pulse rounded bg-hover" /></li>
        ))}
        {!loading && maps.length === 0 && query && <li className="px-4 py-3 text-[13px] text-muted">No map matches “{query}”.</li>}
        {maps.map(m => (
          <li key={m.id} className="group relative">
            <button onClick={() => onSelect(m.id)} aria-current={selected === m.id}
                    className={cn('w-full border-l-2 px-4 py-2.5 text-left transition-colors',
                      selected === m.id ? 'border-ink bg-paper' : 'border-transparent hover:bg-paper')}>
              <span className="flex items-baseline justify-between gap-2 pr-1">
                <span className="truncate text-[14px] font-semibold">{m.team}</span>
                {m.reviewed && <CircleCheck size={14} className="shrink-0 text-ink group-hover:invisible group-has-[:focus-visible]:invisible"
                                            aria-label="Reviewed" />}
              </span>
              <span className="mt-0.5 block truncate text-[12px] text-faint">
                {m.source}{m.versionCount > 1 ? ` · version ${m.versionNumber}` : ''}
              </span>
              <span className="mt-1.5 block text-[12px]"><StatusLine m={m} /></span>
            </button>
            {/* next to the map's button, not inside it: a button can't contain another button */}
            <button onClick={() => onDelete(m)} aria-label={`Delete ${m.team}`} title="Delete this map…"
                    className="absolute top-1.5 right-2 inline-flex h-7 w-7 items-center justify-center rounded-control bg-paper text-muted opacity-0 transition-opacity group-hover:opacity-100 group-has-[:focus-visible]:opacity-100 hover:bg-hover hover:text-danger">
              <Trash2 size={14} />
            </button>
          </li>
        ))}
      </ul>
    </nav>
  )
}
