import { cn } from '../lib/cn'
import type { Pen } from '../lib/model'
import { PEN } from '../lib/pens'

export function LevelChip({ pen, level, unsure = false, size = 'sm', title }:
  { pen: Pen; level?: number | null; unsure?: boolean; size?: 'sm' | 'md'; title?: string }) {
  const box = cn('shrink-0', size === 'sm' ? 'h-[18px] w-[18px] text-[11px]' : 'h-6 w-6 text-[13px]')
  if (level === undefined || level === null) {
    return <span title={title} className={cn(box, 'inline-flex items-center justify-center rounded-[4px] bg-hover text-faint')}>·</span>
  }
  return (
    <span
      title={title}
      className={cn(box, 'inline-flex items-center justify-center rounded-[4px] font-semibold tabular-nums',
        PEN[pen].tint, PEN[pen].ink, unsure && cn('border border-dashed', PEN[pen].border))}
    >
      {level}
    </span>
  )
}
