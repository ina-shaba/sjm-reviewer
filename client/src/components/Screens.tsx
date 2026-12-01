import { RefreshCw } from 'lucide-react'
import type { ReactNode } from 'react'
import { Button } from './ui/button'

function Centered({ title, children }: { title: string; children: ReactNode }) {
  return (
    <div className="flex flex-1 items-center justify-center px-6 py-10">
      <div className="max-w-md text-center">
        <h1 className="text-[17px] font-semibold tracking-[-0.01em]">{title}</h1>
        <div className="mt-2 text-[13.5px] leading-relaxed text-muted">{children}</div>
      </div>
    </div>
  )
}

export function CannotReach({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <Centered title="The maps cannot be loaded">
      <p>{message}</p>
      <Button className="mt-4" onClick={onRetry}><RefreshCw size={14} /> Try again</Button>
    </Centered>
  )
}
