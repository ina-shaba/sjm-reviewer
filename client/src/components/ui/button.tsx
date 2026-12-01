import type { ButtonHTMLAttributes } from 'react'
import { cn } from '../../lib/cn'

type Variant = 'primary' | 'secondary' | 'ghost' | 'danger'

const variants: Record<Variant, string> = {
  primary: 'bg-ink text-white hover:bg-ink/90',
  secondary: 'bg-surface text-ink border border-rule-strong hover:bg-hover',
  ghost: 'text-ink hover:bg-hover',
  danger: 'bg-danger text-white hover:bg-danger/90',
}

export function Button({ variant = 'secondary', className, type = 'button', ...props }:
  ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant }) {
  return (
    <button
      type={type}
      className={cn('inline-flex h-8 items-center gap-1.5 whitespace-nowrap rounded-control px-3 text-[13px] font-medium',
        'transition-colors disabled:pointer-events-none disabled:opacity-40', variants[variant], className)}
      {...props}
    />
  )
}
