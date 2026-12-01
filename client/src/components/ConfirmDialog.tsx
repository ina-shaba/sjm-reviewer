import * as Dialog from '@radix-ui/react-dialog'
import type { ReactNode } from 'react'
import { Button } from './ui/button'

export function ConfirmDialog({ open, title, children, confirm, busy, onConfirm, onCancel }: {
  open: boolean; title: string; children: ReactNode; confirm: string; busy?: boolean
  onConfirm: () => void; onCancel: () => void
}) {
  return (
    <Dialog.Root open={open} onOpenChange={o => { if (!o) onCancel() }}>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 z-40 bg-ink/25" />
        <Dialog.Content className="fixed top-1/2 left-1/2 z-50 w-[440px] max-w-[calc(100vw-32px)] -translate-x-1/2 -translate-y-1/2 rounded-panel border border-rule bg-surface p-6 shadow-[0_16px_48px_rgba(31,41,51,0.16)] outline-none">
          <Dialog.Title className="text-[17px] font-semibold tracking-[-0.01em]">{title}</Dialog.Title>
          <Dialog.Description asChild><div className="mt-2 text-[13px] leading-relaxed text-muted">{children}</div></Dialog.Description>
          <div className="mt-5 flex justify-end gap-2">
            <Button variant="ghost" onClick={onCancel}>Cancel</Button>
            <Button variant="danger" onClick={onConfirm} disabled={busy}>{confirm}</Button>
          </div>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  )
}
