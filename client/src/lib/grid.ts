import type { EvidenceItem, Grid, GridRow } from './model'

export function parseCell(cell: string): { col: string; row: number } | null {
  const m = /^([A-Z]{1,3})(\d{1,5})$/.exec(cell.trim().toUpperCase())
  return m ? { col: m[1], row: Number(m[2]) } : null
}

export const usersOf = (grid: Grid): GridRow[] => grid.users ?? []

export function placeOf(grid: Grid, cell: string): string {
  const at = parseCell(cell)
  if (!at) return cell
  const row = grid.rows.find(r => r.row === at.row)
  const phase = grid.phases.find(p => p.col === at.col)
  if (row && phase) return `${phase.name}, ${row.layer}${row.group ? ` (${row.group})` : ''}`
  const user = usersOf(grid).find(r => r.row === at.row)
  if (user) return `User group table${user.layer ? `, ${user.layer}` : ''}`
  return row ? row.layer : 'Elsewhere on the map'
}

export function evidenceAt(evidence: EvidenceItem[], col: string, row: number): { item: EvidenceItem; index: number }[] {
  const out: { item: EvidenceItem; index: number }[] = []
  evidence.forEach((item, index) => {
    const at = parseCell(item.cell)
    if (at && at.col === col && at.row === row) out.push({ item, index })
  })
  return out
}

export function userColumns(rows: GridRow[]): string[] {
  const cols = new Set<string>()
  rows.forEach(r => Object.keys(r.cells).forEach(c => cols.add(c)))
  return [...cols].sort((a, b) => a.length - b.length || a.localeCompare(b))
}
