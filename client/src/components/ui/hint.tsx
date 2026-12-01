import * as Tooltip from '@radix-ui/react-tooltip'
import type { ReactNode } from 'react'

export function Hint({ text, children, side = 'bottom' }: {
  text: ReactNode
  children: ReactNode
  side?: 'top' | 'bottom' | 'left' | 'right'
}) {
  return (
    <Tooltip.Root>
      <Tooltip.Trigger asChild>{children}</Tooltip.Trigger>
      <Tooltip.Portal>
        <Tooltip.Content side={side} sideOffset={6} collisionPadding={8}
                         className="z-50 max-w-72 rounded-control bg-ink px-2.5 py-1.5 text-[12.5px] leading-snug text-white shadow-[0_8px_24px_rgba(31,41,51,0.16)]">
          {text}
          <Tooltip.Arrow className="fill-ink" />
        </Tooltip.Content>
      </Tooltip.Portal>
    </Tooltip.Root>
  )
}
