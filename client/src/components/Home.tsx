import { ArrowRight, Upload } from 'lucide-react'
import { cn } from '../lib/cn'
import { agreementOf, CRITERIA, LEVELS, TOP_SCORE, type CriterionInfo, type MapSummary } from '../lib/model'
import { PEN } from '../lib/pens'
import { LevelChip } from './LevelChip'
import { Button } from './ui/button'

function Criterion({ c }: { c: CriterionInfo }) {
  const pen = PEN[c.pen]
  return (
    <section aria-labelledby={`about-${c.id}`} className="rounded-panel border border-rule bg-surface p-4">
      <div className="flex items-center gap-2">
        <span className={cn('h-2.5 w-2.5 rounded-full', pen.dot)} aria-hidden="true" />
        <h3 id={`about-${c.id}`} className={cn('text-[15px] font-semibold', pen.ink)}>{c.name}</h3>
      </div>
      <p className="mt-1 text-[12.5px] leading-snug text-muted">
        {c.reads}. In the students’ feedback: “{c.heading}”.
      </p>
      <ol className="mt-3 space-y-2" aria-label={`Levels of ${c.name}`}>
        {LEVELS.map(l => (
          <li key={l} className="grid grid-cols-[18px_1fr] items-start gap-x-2.5 text-[13px] leading-[18px]">
            <LevelChip pen={c.pen} level={l} title={`Level ${l}`} />
            <span className="min-w-0">{c.levels[l]}</span>
          </li>
        ))}
      </ol>
    </section>
  )
}

export function Home({ maps, filtered, onAdd, onOpen }: {
  maps: MapSummary[]
  filtered: boolean
  onAdd: () => void
  onOpen: (id: number) => void
}) {
  const checked = maps.filter(m => m.status.kind === 'checked').length
  const reviewed = maps.filter(m => m.reviewed).length
  const next = maps.find(m => m.status.kind === 'checked' && !m.reviewed)
  const agreement = agreementOf(maps)
  return (
    <main className="min-w-0 flex-1 overflow-y-auto">
      <div className="mx-auto max-w-[960px] px-8 py-8">
        <h1 className="text-[22px] leading-tight font-semibold tracking-[-0.015em]">SJM Reviewer</h1>
        <p className="mt-2 max-w-[70ch] text-[14px] leading-relaxed text-muted">
          The model reads each Systemic Journey Map on four criteria of systems thinking. For each, it proposes a
          level from 0 to 3 and marks the cells it read as evidence; you decide the level. The four levels add up to the
          map’s systems thinking score, out of {TOP_SCORE}.
        </p>
        <div className="mt-4 flex flex-wrap items-center gap-2">
          {next && <Button variant="primary" onClick={() => onOpen(next.id)}>Review {next.team} <ArrowRight size={14} /></Button>}
          {maps.length === 0 && <Button variant="primary" onClick={onAdd}><Upload size={14} /> Add maps</Button>}
          <span className={cn('text-[13px] text-muted', (next || maps.length === 0) && 'ml-1')}>
            {maps.length > 0 ? `${maps.length} ${maps.length === 1 ? 'map' : 'maps'} · ${checked} checked · ${reviewed} reviewed`
              : filtered ? 'No maps from this source yet.'
              : 'No maps yet. Add the FigJam table exported as CSV, or Excel files.'}
          </span>
        </div>
        {agreement.set > 0 && (
          <p className="mt-3 text-[13px] text-muted">
            You agreed with the model on{' '}
            <span className="font-semibold text-ink tabular-nums">{agreement.same} of {agreement.set}</span>{' '}
            {agreement.set === 1 ? 'level' : 'levels'} you set ({Math.round((100 * agreement.same) / agreement.set)}%).
          </p>
        )}

        <h2 className="mt-8 text-[15px] font-semibold">The four criteria</h2>
        <div className="mt-3 grid gap-3 lg:grid-cols-2">
          {CRITERIA.map(c => <Criterion key={c.id} c={c} />)}
        </div>
      </div>
    </main>
  )
}
