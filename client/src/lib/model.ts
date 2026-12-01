import type { Criterion as CriterionId, MapSummary } from '../api/generated/types.gen'

export type {
  CheckResult, CriterionLevel, CriterionView, EvidenceItem, Feedback, Grid, GridRow, ImportFile, ImportPreview,
  MapDetail, MapStatus, MapSummary, ModelOffer, ModelServer, ModelStatus, Review, VersionInfo,
} from '../api/generated/types.gen'
export type { CriterionId }

export type Pen = 'coverage' | 'connections' | 'change' | 'tradeoffs'

export interface CriterionInfo {
  id: CriterionId
  name: string
  pen: Pen
  heading: string
  reads: string
  direction: 'down' | 'across' | 'scan'
  levels: readonly [string, string, string, string]
}

export const CRITERIA: CriterionInfo[] = [
  { id: 'coverage', name: 'Coverage', pen: 'coverage', heading: 'Look beyond your users',
    reads: 'Reads the two impact rows one by one', direction: 'down',
    levels: [
      'Both rows are empty.',
      'One row is missing, or both stay generic.',
      'Both rows are there, and at least one is concrete.',
      'Both rows are concrete, and both add at least two new things.',
    ] },
  { id: 'connections', name: 'Connections', pen: 'connections', heading: 'Show what leads to what',
    reads: 'Reads each phase from top to bottom', direction: 'down',
    levels: [
      'No phase has linked cells.',
      'Cells are linked, but fewer than half of the phases have a visible link.',
      'At least half of the phases have visible links, but none ripples out.',
      'At least half of the phases have visible links, and at least one of them ripples out.',
    ] },
  { id: 'change_over_time', name: 'Change over time', pen: 'change', heading: 'Let something grow',
    reads: 'Reads one row from left to right', direction: 'across',
    levels: [
      'The phases could be in any order.',
      'A list of separate things, one per phase.',
      'One thing grows, but the phases don’t follow from each other, or it stays at the same level. E.g. “runs 1 km”, “runs 5 km”, “runs 10 km”.',
      'One thing grows, each phase follows from the one before, and it climbs to a bigger level. E.g. “runs 1 km”, “builds a daily habit”, “joins a running club and brings friends”.',
    ] },
  { id: 'trade_offs', name: 'Trade-offs', pen: 'tradeoffs', heading: 'Show the price',
    reads: 'Scans the whole map for costs', direction: 'scan',
    levels: [
      'Only wins: no cost of the product anywhere.',
      'A cost is named, but not who or what is harmed by it. E.g. “risk of over-marketing”, “uses more energy”.',
      'A cost, and who or what is harmed by it. E.g. “faster delivery pushes couriers to rush”.',
      'Both sides, connected by the map: who gains, who pays because of it, and what it costs them. E.g. “faster delivery delights users, but pressures couriers into unsafe speeds and lower pay”.',
    ] },
]

export const isCriterion = (value: string | null): value is CriterionId => CRITERIA.some(c => c.id === value)

export const criterionInfo = (id: CriterionId): CriterionInfo => CRITERIA.find(c => c.id === id) ?? CRITERIA[0]

export const LEVELS = [0, 1, 2, 3] as const

export const TOP_SCORE = CRITERIA.length * LEVELS[LEVELS.length - 1]

export interface Score {
  total: number
  confirmed: boolean
}

type Levels = Partial<Record<CriterionId, { yours?: number | null; model?: number | null }>>

export function scoreOf(levels: Levels): Score | null {
  let total = 0
  for (const c of CRITERIA) {
    const level = levels[c.id]?.yours ?? levels[c.id]?.model
    if (level === null || level === undefined) return null
    total += level
  }
  return { total, confirmed: CRITERIA.every(c => (levels[c.id]?.yours ?? null) !== null) }
}

export interface Agreement {
  same: number
  set: number
}

export function agreementOf(maps: MapSummary[]): Agreement {
  let same = 0
  let set = 0
  for (const m of maps) {
    for (const l of m.levels) {
      const model = l.model ?? null
      const yours = l.yours ?? null
      if (model === null || yours === null) continue
      set += 1
      if (model === yours) same += 1
    }
  }
  return { same, set }
}
