import { isCriterion, type CriterionId } from './model'

export interface Selection {
  map: number | null
  version: number | null
  criterion: CriterionId
  source: string | null
}

const number = (v: string | null) => (v && /^\d+$/.test(v) ? Number(v) : null)

export function readSelection(): Selection {
  const p = new URLSearchParams(window.location.search)
  const c = p.get('c')
  return { map: number(p.get('map')), version: number(p.get('v')), criterion: isCriterion(c) ? c : 'coverage',
    source: p.get('source') || null }
}

export function writeSelection(s: Selection): void {
  const p = new URLSearchParams(window.location.search)
  const set = (k: string, v: string | number | null) => (v === null || v === '' ? p.delete(k) : p.set(k, String(v)))
  set('map', s.map)
  set('v', s.version)
  set('c', s.criterion === 'coverage' ? null : s.criterion)
  set('source', s.source)
  const query = p.toString().replace(/=(?=&|$)/g, '')
  const url = `${window.location.pathname}${query ? `?${query}` : ''}`
  if (url !== `${window.location.pathname}${window.location.search}`) window.history.replaceState(null, '', url)
}
