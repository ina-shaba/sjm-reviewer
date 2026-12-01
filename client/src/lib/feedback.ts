import { CRITERIA, type CriterionView, type Feedback, type MapDetail } from './model'

export function feedbackOf(view: CriterionView | undefined): Feedback | null {
  if (!view) return null
  return view.review.feedback ?? view.result?.feedback ?? null
}

export const allChecked = (detail: MapDetail) => CRITERIA.every(c => detail.criteria.find(v => v.criterion === c.id)?.status === 'done')

export function feedbackText(detail: MapDetail, drafts: Partial<Record<string, Feedback | null>> = {}): string {
  const parts = CRITERIA.map(c => {
    const view = detail.criteria.find(v => v.criterion === c.id)
    const draft = drafts[c.id]
    const f = draft !== undefined ? (draft ?? view?.result?.feedback ?? null) : feedbackOf(view)
    if (!f) return null
    const body = [f.shows.trim(), f.missing.trim()].filter(Boolean).join(' ')
    const question = f.question.trim()
    if (!body && !question) return null
    return [c.heading, body, question ? `To work on: ${question}` : ''].filter(Boolean).join('\n')
  }).filter(Boolean)
  return `Feedback on your journey map (${detail.team})\n\n${parts.join('\n\n')}\n`
}
