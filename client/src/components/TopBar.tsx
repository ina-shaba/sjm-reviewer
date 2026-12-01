import * as Dropdown from '@radix-ui/react-dropdown-menu'
import { Check, ChevronDown, CircleAlert, Download, Loader, Plus, Settings } from 'lucide-react'
import type { ModelStatus } from '../lib/model'
import { Button } from './ui/button'

function Mark() {
  return (
    <span className="grid grid-cols-2 gap-[2px]" aria-hidden="true">
      <span className="h-[7px] w-[7px] rounded-[2px] bg-coverage" />
      <span className="h-[7px] w-[7px] rounded-[2px] bg-connections" />
      <span className="h-[7px] w-[7px] rounded-[2px] bg-change" />
      <span className="h-[7px] w-[7px] rounded-[2px] bg-tradeoffs" />
    </span>
  )
}

const menu = 'z-50 min-w-48 rounded-panel border border-rule bg-surface p-1 text-[13px] shadow-[0_8px_24px_rgba(31,41,51,0.10)]'
const item = 'flex cursor-default items-center justify-between gap-6 rounded-[4px] px-2.5 py-1.5 outline-none data-[highlighted]:bg-hover'

export function TopBar({ sources, source, onSource, counts, onAdd, onExport, exporting, model, onSettings, home,
  onHome }: {
  sources: string[]
  source: string | null
  onSource: (s: string | null) => void
  counts: { maps: number; checked: number; reviewed: number }
  onAdd: () => void
  onExport: () => void
  exporting: boolean
  model: ModelStatus | undefined
  onSettings: () => void
  home: boolean
  onHome: () => void
}) {
  return (
    <header className="flex h-14 shrink-0 items-center gap-5 border-b border-rule bg-surface px-5">
      <div className="flex items-center gap-2.5">
        <button onClick={onHome} aria-current={home ? 'page' : undefined} title="Home: the four criteria and the next map"
                className="-mx-1.5 inline-flex h-8 items-center gap-2.5 rounded-control px-1.5 hover:bg-hover">
          <Mark />
          <span className="text-[15px] font-semibold tracking-[-0.01em]">SJM Reviewer</span>
        </button>
      </div>

      <Dropdown.Root>
        <Dropdown.Trigger asChild>
          <button className="inline-flex h-8 max-w-64 items-center gap-1.5 rounded-control px-2.5 text-[13px] text-ink hover:bg-hover">
            <span className="truncate">{source ?? 'All sources'}</span> <ChevronDown size={14} className="shrink-0 text-muted" />
          </button>
        </Dropdown.Trigger>
        <Dropdown.Portal>
          <Dropdown.Content align="start" sideOffset={6} className={menu}>
            {[null, ...sources].map(s => (
              <Dropdown.Item key={s ?? 'all'} onSelect={() => onSource(s)} className={item}>
                {s ?? 'All sources'}
                {source === s && <Check size={14} />}
              </Dropdown.Item>
            ))}
          </Dropdown.Content>
        </Dropdown.Portal>
      </Dropdown.Root>

      <p className="hidden text-[13px] text-muted lg:block">
        {counts.checked} of {counts.maps} {counts.maps === 1 ? 'map' : 'maps'} checked, {counts.reviewed} reviewed
      </p>

      <div className="ml-auto flex items-center gap-2">
        <Button onClick={onAdd}><Plus size={15} /> Add maps</Button>
        <Button onClick={onExport} disabled={exporting || counts.maps === 0}
                title={source ? `The scores of the maps from ${source} as an Excel file` : 'The scores of all maps as an Excel file'}>
          {exporting ? <Loader size={15} className="animate-spin" /> : <Download size={15} />} Export
        </Button>
        {model && !model.connected
          ? <Button onClick={onSettings} className="text-warn-ink" title={model.message ?? undefined}>
              <CircleAlert size={15} /> Model not connected
            </Button>
          : <Button variant="ghost" onClick={onSettings} className="w-8 justify-center px-0" aria-label="Settings"
                    title="Settings: the model, its server and its key">
              <Settings size={16} />
            </Button>}
      </div>
    </header>
  )
}
