import { ArrowDown, ArrowRight, ChevronDown, ChevronRight, Grid2x2 } from 'lucide-react'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { cn } from '../lib/cn'
import { evidenceAt, parseCell, userColumns, usersOf } from '../lib/grid'
import type { CriterionInfo, EvidenceItem, Grid, GridRow } from '../lib/model'
import { PEN } from '../lib/pens'
import { safeStorage } from '../lib/storage'

function marked(text: string, quotes: string[], markClass: string): ReactNode {
  const spans: [number, number][] = []
  for (const q of quotes) {
    const at = q ? text.toLowerCase().indexOf(q.toLowerCase()) : -1
    spans.push(at >= 0 ? [at, at + q.length] : [0, text.length])
  }
  spans.sort((a, b) => a[0] - b[0])
  const out: ReactNode[] = []
  let pos = 0
  spans.forEach(([start, end], i) => {
    if (end <= pos) return
    start = Math.max(start, pos)
    if (start > pos) out.push(text.slice(pos, start))
    out.push(<mark key={i} className={cn(markClass, 'text-ink')}>{text.slice(start, end)}</mark>)
    pos = end
  })
  if (pos < text.length) out.push(text.slice(pos))
  return out
}

const DIRECTION = { down: ArrowDown, across: ArrowRight, scan: Grid2x2 }

const LABEL = 104, PHASE = 112, USER = 140

const STICK_LEFT = 'sticky -left-5 z-20 shadow-[1px_0_0_var(--color-rule)]'
const STICK_TOP = 'sticky top-0 z-20 shadow-[0_1px_0_var(--color-rule)]'
const STICK_CORNER = 'sticky top-0 -left-5 z-30 shadow-[1px_1px_0_var(--color-rule)]'

function columns(count: number, narrowest: number) {
  return { gridTemplateColumns: `${LABEL}px repeat(${count}, minmax(${narrowest}px, 1fr))`,
           minWidth: `${LABEL + count * (narrowest + 1) + 2}px` }
}

function Cell({ text, col, row, evidence, focused, pen, serif = true }: {
  text: string | undefined; col: string; row: number; evidence: EvidenceItem[]; focused: number | null
  pen: (typeof PEN)[keyof typeof PEN]; serif?: boolean
}) {
  const here = evidenceAt(evidence, col, row)
  const isFocused = here.some(e => e.index === focused)
  return (
    <div data-cell={`${col}${row}`} data-evidence={here.length ? here.map(e => e.index).join(' ') : undefined}
         className={cn('relative px-2.5 py-2 text-[12.5px] leading-[1.45]', serif && 'font-serif',
           text ? 'bg-surface' : 'bg-paper',
           here.length ? 'text-ink' : evidence.length ? 'text-muted' : 'text-ink',
           here.length > 0 && cn('before:absolute before:inset-y-0 before:left-0 before:w-[3px]', pen.bar),
           isFocused && cn('z-10 ring-2 ring-inset', pen.ring))}>
      {text ? (here.length ? marked(text, here.map(e => e.item.quote), pen.mark) : text) : null}
    </div>
  )
}

function UserTable({ rows, evidence, focused, pen }: {
  rows: GridRow[]; evidence: EvidenceItem[]; focused: number | null; pen: (typeof PEN)[keyof typeof PEN]
}) {
  const [open, setOpen] = useState(() => safeStorage.getItem('users-open') === '1')
  const cols = userColumns(rows)
  if (cols.length === 0) return null
  const quoted = evidence.some(e => rows.some(r => r.row === parseCell(e.cell)?.row))
  const shown = open || quoted
  const groups = rows.slice(1).map(r => r.layer).filter(Boolean)
  const toggle = () => setOpen(o => { safeStorage.setItem('users-open', o ? '0' : '1'); return !o })
  return (
    <section aria-label="User groups" className="mb-3">
      <button onClick={toggle} disabled={quoted} aria-expanded={shown}
              className="mb-1.5 flex max-w-full items-center gap-1 rounded-[4px] px-1 text-left text-[12.5px] text-muted hover:bg-hover disabled:hover:bg-transparent">
        {shown ? <ChevronDown size={14} className="shrink-0" /> : <ChevronRight size={14} className="shrink-0" />}
        <span className="font-semibold text-ink">User groups</span>
        <span className="truncate">{groups.length ? groups.join(' · ') : 'the table above the journey'}</span>
        {quoted && <span className={cn('shrink-0', pen.ink)}>· quoted for this criterion</span>}
      </button>
      {shown && <div className="grid gap-px overflow-clip rounded-panel border border-rule bg-rule"
           style={columns(cols.length, USER)}>
        {rows.map((r, ri) => (
          <div key={r.row} className="contents">
            <div className={cn(STICK_LEFT, 'bg-surface px-2.5 py-2 text-[12px] leading-snug', ri === 0 ? 'font-semibold text-ink' : 'text-muted')}>
              {r.layer}
            </div>
            {cols.map(c => ri === 0
              ? <div key={c} className="bg-surface px-2.5 py-2 text-[12px] leading-snug font-semibold">{r.cells[c]}</div>
              : <Cell key={c} text={r.cells[c]} col={c} row={r.row} evidence={evidence} focused={focused} pen={pen} />)}
          </div>
        ))}
      </div>}
    </section>
  )
}

export function MapGrid({ grid, criterion, evidence, focused, scrollTo }: {
  grid: Grid
  criterion: CriterionInfo
  evidence: EvidenceItem[]
  focused: number | null
  scrollTo: { index: number; at: number } | null
}) {
  const pen = PEN[criterion.pen]
  const Direction = DIRECTION[criterion.direction]
  const box = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!scrollTo) return
    box.current?.querySelector(`[data-evidence~="${scrollTo.index}"]`)
      ?.scrollIntoView({ block: 'nearest', inline: 'nearest', behavior: 'smooth' })
  }, [scrollTo])

  return (
    <div ref={box} role="region" aria-label="Map" tabIndex={0}
         className="min-h-0 flex-1 scroll-pt-[88px] scroll-pl-[106px] overflow-auto px-5 pb-6 outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ink/30">
      <UserTable rows={usersOf(grid)} evidence={evidence} focused={focused} pen={pen} />
      <div className="grid gap-px overflow-clip rounded-panel border border-rule bg-rule"
           style={columns(grid.phases.length, PHASE)}>
        <div className={cn(STICK_CORNER, 'flex items-start gap-1.5 bg-surface px-2.5 py-2 text-[11.5px] leading-snug', pen.ink)}>
          <Direction size={13} className="mt-px shrink-0" aria-hidden="true" />
          <span>{criterion.reads}</span>
        </div>
        {grid.phases.map(p => (
          <div key={p.col} className={cn(STICK_TOP, 'bg-surface px-2.5 py-2 text-[12.5px] font-semibold')}>{p.name}</div>
        ))}

        {grid.rows.map((row, ri) => {
          const continued = ri > 0 && grid.rows[ri - 1].layer === row.layer && grid.rows[ri - 1].group === row.group
          return (
            <div key={row.row} className="contents">
              <div className={cn(STICK_LEFT, 'bg-surface px-2.5 py-2 text-[12px] leading-snug', continued ? 'text-faint' : 'text-muted')}>
                {row.layer}
                {row.group && <span className="mt-0.5 block text-[11px] text-faint">{row.group}</span>}
              </div>
              {grid.phases.map(p => (
                <Cell key={p.col} text={row.cells[p.col]} col={p.col} row={row.row} evidence={evidence} focused={focused} pen={pen} />
              ))}
            </div>
          )
        })}
      </div>
    </div>
  )
}
