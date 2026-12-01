import { AlertCircle, ArrowRight, Check, Clock, Loader, RotateCcw } from 'lucide-react'
import { useId, useLayoutEffect, useRef, type ReactNode } from 'react'
import { reviews, useReviews, type Draft } from '../api/reviews'
import { cn } from '../lib/cn'
import { placeOf } from '../lib/grid'
import { LEVELS, type CriterionInfo, type CriterionView, type Feedback, type MapDetail } from '../lib/model'
import { PEN } from '../lib/pens'
import { Button } from './ui/button'
import { Hint } from './ui/hint'

const COUNT = ['no', 'one', 'two', 'three', 'four', 'five']

function runsText(runs: number[]): string {
  const list = runs.join(', ').replace(/, (\d+)$/, ' and $1')
  return `The ${COUNT[runs.length] ?? runs.length} runs gave ${list}`
}

function Field({ label, value, onChange, rows = 2, placeholder }: {
  label: string; value: string; onChange: (v: string) => void; rows?: number; placeholder?: string
}) {
  const id = useId()
  const ref = useRef<HTMLTextAreaElement>(null)
  useLayoutEffect(() => {
    const el = ref.current
    if (!el) return
    el.style.height = 'auto'
    el.style.height = `${el.scrollHeight + 2}px`
  }, [value])
  return (
    <div>
      <label htmlFor={id} className="mb-1 block text-[12px] text-muted">{label}</label>
      <textarea ref={ref} id={id} value={value} rows={rows} placeholder={placeholder} onChange={e => onChange(e.target.value)}
                className="w-full resize-none overflow-hidden rounded-control border border-rule bg-surface px-2.5 py-2 text-[13px] leading-snug outline-none placeholder:text-faint focus:border-rule-strong" />
    </div>
  )
}

function Section({ title, children, aside }: { title: string; children: ReactNode; aside?: ReactNode }) {
  return (
    <section className="border-t border-rule px-5 py-4">
      <div className="mb-2 flex items-baseline justify-between gap-3">
        <h3 className="text-[13px] font-semibold">{title}</h3>
        {aside}
      </div>
      {children}
    </section>
  )
}

function SaveLine({ versionId, criterion }: { versionId: number; criterion: CriterionInfo['id'] }) {
  const state = reviews.state(versionId, criterion)
  if (state.status === 'idle') return null
  if (state.status === 'failed') {
    return (
      <span className="flex items-center gap-1.5 text-[12px] text-warn-ink" role="alert">
        <AlertCircle size={13} /> Not saved: {state.message}
        <button className="font-semibold underline underline-offset-2" onClick={() => reviews.retry(versionId, criterion)}>Try again</button>
      </span>
    )
  }
  return (
    <span className="flex items-center gap-1 text-[12px] text-faint" aria-live="polite">
      {state.status === 'saved' ? <><Check size={13} /> Saved</> : 'Saving…'}
    </span>
  )
}

function Waiting({ view, problems, pen, onStart }: {
  view: CriterionView; problems: string[]; pen: (typeof PEN)[keyof typeof PEN]; onStart: () => void
}) {
  if (view.status === 'running') {
    return <p className="mt-3 flex items-start gap-2 text-[13px] leading-relaxed text-muted">
      <Loader size={15} className="mt-0.5 shrink-0 animate-spin" /> The model is reading the map for this criterion. This takes a few minutes; the panel updates by itself.
    </p>
  }
  if (view.status === 'queued') {
    return (
      <div className="mt-3 text-[13px] leading-relaxed text-muted">
        <p className="flex items-start gap-2">
          <Clock size={15} className="mt-0.5 shrink-0" /> Waiting to be checked. The panel updates by itself.
        </p>
        {view.error && (
          <p className="mt-1 pl-[23px] text-[12px]">
            The last try didn’t get through, so it runs again by itself.{' '}
            <Hint text={view.error}><button className="underline underline-offset-2">What happened</button></Hint>
          </p>
        )}
      </div>
    )
  }
  if (view.status === 'held') {
    return (
      <div className="mt-3 rounded-control border border-dashed border-rule-strong px-3 py-2.5 text-[13px] leading-snug">
        <p className="font-semibold text-warn-ink">Not checked yet{problems.length ? ':' : ', because the map has a problem.'}</p>
        {problems.map(p => <p key={p} className="mt-1 text-warn-ink">{p}</p>)}
        <p className="mt-1.5 text-muted">Ask the students to fix it in FigJam and add the map again, or check it as it is.</p>
        <Button className="mt-2" onClick={onStart}>Check anyway</Button>
      </div>
    )
  }
  return (
    <div className={cn('mt-3 rounded-control border border-dashed px-3 py-2.5 text-[13px] leading-snug', pen.border)}>
      <p className="font-semibold">The check failed.</p>
      {view.error && <p className="mt-1 break-words text-[12px] text-muted">{view.error}</p>}
      <Button className="mt-2" onClick={onStart}><RotateCcw size={14} /> Try again</Button>
    </div>
  )
}

function levelText(criterion: CriterionInfo, level: (typeof LEVELS)[number]) {
  return <><span className="font-semibold">Level {level}:</span> {criterion.levels[level]}</>
}

export function CriterionPanel({ detail, view, criterion, next, onFocus, onShowEvidence, onStartChecks }: {
  detail: MapDetail
  view: CriterionView
  criterion: CriterionInfo
  next: { label: string; go: () => void } | null
  onFocus: (i: number | null) => void
  onShowEvidence: (i: number) => void
  onStartChecks: () => void
}) {
  useReviews()
  const pen = PEN[criterion.pen]
  const versionId = detail.version.id
  const draft = reviews.draft(versionId, criterion.id)
  const level = draft ? draft.level : view.review.level ?? null
  const note = draft ? draft.note : view.review.note
  const edited = draft ? draft.feedback : view.review.feedback ?? null
  const result = view.result ?? null
  const feedback: Feedback | null = edited ?? result?.feedback ?? null
  const change = (patch: Partial<Draft>, now = false) =>
    reviews.change(versionId, criterion.id, { level, note, feedback: edited, ...patch }, now)

  return (
    <aside className="flex h-full flex-col overflow-y-auto bg-surface" aria-label={criterion.name}>
      <div className="px-5 pt-5 pb-4">
        <h2 className={cn('text-[18px] font-semibold tracking-[-0.01em]', pen.ink)}>{criterion.name}</h2>
        {result ? <>
          <div className="mt-3 flex items-center gap-3">
            <div className="flex gap-1" aria-label={`Model: ${result.level} of 3`}>
              {LEVELS.map(l => (
                <Hint key={l} side="top" text={levelText(criterion, l)}>
                  <span className={cn('inline-flex h-7 w-7 cursor-default items-center justify-center rounded-[5px] text-[13px] font-semibold tabular-nums',
                          l === result.level ? cn(pen.tint, pen.ink, 'border', pen.border) : 'bg-paper text-faint')}>
                    {l}
                  </span>
                </Hint>
              ))}
            </div>
            <span className="text-[12.5px] leading-tight font-semibold">Model: {result.level} of 3</span>
          </div>
          {result.unsure && (
            <p className={cn('mt-3 rounded-control border border-dashed px-3 py-2 text-[12.5px] leading-snug', pen.border, pen.ink)}>
              {runsText(result.runs)}. Worth a closer look.
            </p>
          )}
          {result.why && <p className="mt-3 text-[13px] leading-relaxed">{result.why}</p>}
        </> : <Waiting view={view} problems={detail.problems} pen={pen} onStart={onStartChecks} />}
      </div>

      {result && (
        <Section title="Evidence" aside={<span className="text-[12px] text-faint">Marked on the map</span>}>
          {result.evidence.length === 0
            ? <p className="text-[13px] text-muted">The model quoted no cells for this criterion.</p>
            : <ul className="space-y-1">
              {result.evidence.map((e, i) => (
                <li key={i}>
                  <button onMouseEnter={() => onFocus(i)} onMouseLeave={() => onFocus(null)} onFocus={() => onFocus(i)}
                          onBlur={() => onFocus(null)} onClick={() => onShowEvidence(i)}
                          className="w-full rounded-control px-2.5 py-1.5 text-left hover:bg-paper">
                    <span className="block text-[11.5px] text-muted">{placeOf(detail.grid, e.cell)}</span>
                    <span className="block font-serif text-[13px] leading-snug">
                      <mark className={cn(pen.mark, 'text-ink')}>{e.quote}</mark>
                    </span>
                  </button>
                </li>
              ))}
            </ul>}
        </Section>
      )}

      <Section title="Your level" aside={<SaveLine versionId={versionId} criterion={criterion.id} />}>
        <div className="flex flex-wrap items-center gap-2">
          <div className="flex gap-1" role="radiogroup" aria-label="Your level">
            {LEVELS.map(l => (
              <Hint key={l} side="top" text={<>{levelText(criterion, l)}{level === l && <span className="mt-1 block opacity-75">Click again to clear.</span>}</>}>
                <button role="radio" aria-checked={level === l} onClick={() => change({ level: level === l ? null : l }, true)}
                        className={cn('h-8 w-9 rounded-control border text-[13px] font-semibold tabular-nums transition-colors',
                          level === l ? 'border-ink bg-ink text-white' : 'border-rule-strong bg-surface hover:bg-hover')}>
                  {l}
                </button>
              </Hint>
            ))}
          </div>
          {result && (
            <Button variant="ghost" onClick={() => change({ level: result.level }, true)} disabled={level === result.level}>
              Agree with {result.level}
            </Button>
          )}
        </div>
        <div className="mt-3">
          <Field label="Note for yourself" value={note} onChange={v => change({ note: v })} placeholder="For example, why you chose this level" />
        </div>
      </Section>

      {result && feedback && (
        <Section title="Feedback for the students"aside={<span className="text-[12px] text-faint">{criterion.heading}</span>}>
          <div className="space-y-2.5">
            <Field label="What the map shows" value={feedback.shows} rows={3} onChange={v => change({ feedback: { ...feedback, shows: v } })} />
            <Field label="What’s missing" value={feedback.missing} onChange={v => change({ feedback: { ...feedback, missing: v } })}
                   placeholder="Nothing is missing at this level" />
            <Field label="Question to work on" value={feedback.question} onChange={v => change({ feedback: { ...feedback, question: v } })} />
          </div>
          {edited && (
            <button className="mt-2.5 inline-flex items-center gap-1 text-[12px] text-muted underline-offset-2 hover:underline"
                    onClick={() => change({ feedback: null }, true)}>
              <RotateCcw size={12} /> Back to the generated feedback
            </button>
          )}
        </Section>
      )}

      {next && (
        <div className="sticky bottom-0 mt-auto flex justify-end border-t border-rule bg-surface px-5 py-3">
          <Button onClick={next.go}>{next.label} <ArrowRight size={14} /></Button>
        </div>
      )}
    </aside>
  )
}
