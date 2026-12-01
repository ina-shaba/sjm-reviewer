import { reviews } from '../api/reviews'
import { cn } from '../lib/cn'
import { CRITERIA, scoreOf, TOP_SCORE, type MapDetail, type MapSummary, type Score } from '../lib/model'
import { Hint } from './ui/hint'

export function detailScore(detail: MapDetail): Score | null {
  return scoreOf(Object.fromEntries(CRITERIA.map(c => {
    const view = detail.criteria.find(v => v.criterion === c.id)
    const draft = reviews.draft(detail.version.id, c.id)
    return [c.id, { yours: draft ? draft.level : view?.review.level ?? null,
      model: view?.status === 'done' ? view.result?.level ?? null : null }]
  })))
}

export const summaryScore = (m: MapSummary): Score | null => scoreOf(Object.fromEntries(m.levels.map(l => [l.criterion, l])))

const words = (score: Score | null) => (score
  ? `Systems thinking: ${score.total} of ${TOP_SCORE}${score.confirmed ? '' : ', proposed'}`
  : `Systems thinking: not known yet, of ${TOP_SCORE}`)

export function ScoreBadge({ score }: { score: Score | null }) {
  const hint = score === null ? 'The four levels added up, once all four criteria are checked.'
    : score.confirmed ? 'The four levels you set, added up.'
    : 'The four levels added up. Proposed: where you haven’t set a level, it counts the model’s.'
  return (
    <Hint text={hint}>
      <span tabIndex={0} role="img" aria-label={words(score)}
            className={cn('inline-flex h-7 shrink-0 items-center gap-2 rounded-control border px-2.5 text-[12.5px]',
              score?.confirmed ? 'border-ink text-ink' : 'border-dashed border-rule-strong text-muted')}>
        Systems thinking
        <span className="tabular-nums">
          <span className="text-[15px] font-semibold text-ink">{score ? score.total : '–'}</span>/{TOP_SCORE}
        </span>
        {score && !score.confirmed && <span className="text-faint">proposed</span>}
      </span>
    </Hint>
  )
}

export function ScoreText({ score }: { score: Score | null }) {
  if (!score) return null
  return (
    <span title={words(score)}
          className={cn('ml-1 text-[12px] tabular-nums', score.confirmed ? 'font-semibold text-ink' : 'text-faint')}>
      {score.total}/{TOP_SCORE}
    </span>
  )
}
