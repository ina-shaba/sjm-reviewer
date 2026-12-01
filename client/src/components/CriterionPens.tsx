import { AlertCircle, Clock, Loader } from 'lucide-react'
import { reviews, useReviews } from '../api/reviews'
import { cn } from '../lib/cn'
import { CRITERIA, type CriterionId, type MapDetail } from '../lib/model'
import { PEN } from '../lib/pens'
import { LevelChip } from './LevelChip'

export function CriterionPens({ detail, active, onPick }: {
  detail: MapDetail
  active: CriterionId
  onPick: (c: CriterionId) => void
}) {
  useReviews()
  return (
    <div role="tablist" aria-label="Criteria" className="flex flex-wrap gap-1.5 px-5 pb-3">
      {CRITERIA.map(c => {
        const view = detail.criteria.find(v => v.criterion === c.id)
        const draft = reviews.draft(detail.version.id, c.id)
        const yours = draft ? draft.level : view?.review.level ?? null
        const on = c.id === active
        const status = view?.status ?? 'queued'
        return (
          <button key={c.id} role="tab" aria-selected={on} onClick={() => onPick(c.id)}
                  className={cn('flex h-9 items-center gap-2 rounded-control border px-2.5 text-[13px] transition-colors',
                    on ? cn(PEN[c.pen].tint, PEN[c.pen].border) : 'border-rule bg-surface hover:bg-hover')}>
            <span className={cn('h-2.5 w-2.5 rounded-full', PEN[c.pen].dot)} aria-hidden="true" />
            <span className={cn('font-semibold', on && PEN[c.pen].ink)}>{c.name}</span>
            {status === 'done' && <LevelChip pen={c.pen} level={view?.result?.level} unsure={view?.result?.unsure} title="Model" />}
            {status === 'running' && <Loader size={13} className="animate-spin text-muted" aria-label="Checking" />}
            {status === 'queued' && <Clock size={13} className="text-faint" aria-label="Waiting" />}
            {(status === 'failed' || status === 'held') && <AlertCircle size={13} className="text-warn-ink" aria-label="Not checked" />}
            {yours !== null && <span className="text-[12px] text-muted">you {yours}</span>}
          </button>
        )
      })}
    </div>
  )
}
