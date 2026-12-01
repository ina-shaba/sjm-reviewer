import type { Pen } from './model'

// full class names, so Tailwind finds them
export const PEN: Record<Pen, { dot: string; tint: string; ink: string; border: string; ring: string; mark: string; bar: string }> = {
  coverage: { dot: 'bg-coverage', tint: 'bg-coverage-tint', ink: 'text-coverage-ink', border: 'border-coverage',
    ring: 'ring-coverage', mark: 'mark-coverage', bar: 'before:bg-coverage' },
  connections: { dot: 'bg-connections', tint: 'bg-connections-tint', ink: 'text-connections-ink', border: 'border-connections',
    ring: 'ring-connections', mark: 'mark-connections', bar: 'before:bg-connections' },
  change: { dot: 'bg-change', tint: 'bg-change-tint', ink: 'text-change-ink', border: 'border-change',
    ring: 'ring-change', mark: 'mark-change', bar: 'before:bg-change' },
  tradeoffs: { dot: 'bg-tradeoffs', tint: 'bg-tradeoffs-tint', ink: 'text-tradeoffs-ink', border: 'border-tradeoffs',
    ring: 'ring-tradeoffs', mark: 'mark-tradeoffs', bar: 'before:bg-tradeoffs' },
}
