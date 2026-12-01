import { useMutation } from '@tanstack/react-query'
import { Loader } from 'lucide-react'
import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { Group, Panel, Separator, useDefaultLayout } from 'react-resizable-panels'
import { downloadName, messageOf } from './api/client'
import { deleteMap, exportScores, renameMap, startChecks } from './api/generated/sdk.gen'
import type { ImportResult } from './api/generated/types.gen'
import { queryClient, refreshMaps, useMap, useMaps, useModel, useSources } from './api/queries'
import { reviews } from './api/reviews'
import { AddMapsDialog } from './components/AddMapsDialog'
import { ConfirmDialog } from './components/ConfirmDialog'
import { CriterionPanel } from './components/CriterionPanel'
import { CriterionPens } from './components/CriterionPens'
import { Home } from './components/Home'
import { MapGrid } from './components/MapGrid'
import { MapHeader } from './components/MapHeader'
import { MapList } from './components/MapList'
import { CannotReach } from './components/Screens'
import { SettingsDialog } from './components/SettingsDialog'
import { TopBar } from './components/TopBar'
import { Button } from './components/ui/button'
import { allChecked, feedbackText } from './lib/feedback'
import { CRITERIA, criterionInfo, type CriterionId, type Feedback, type MapDetail } from './lib/model'
import { readSelection, writeSelection, type Selection } from './lib/selection'
import { safeStorage } from './lib/storage'

async function copyText(text: string): Promise<boolean> {
  try {
    await navigator.clipboard.writeText(text)
    return true
  } catch {
    const area = document.createElement('textarea')
    area.value = text
    area.setAttribute('readonly', '')
    area.style.position = 'fixed'
    area.style.opacity = '0'
    document.body.append(area)
    area.select()
    const ok = document.execCommand('copy')
    area.remove()
    return ok
  }
}

function resultText(r: ImportResult): string {
  const parts = [
    r.added ? `${r.added} new ${r.added === 1 ? 'map' : 'maps'}` : null,
    r.newVersions ? `${r.newVersions} new ${r.newVersions === 1 ? 'version' : 'versions'}` : null,
    r.unchanged ? `${r.unchanged} unchanged, not added again` : null,
  ].filter(Boolean)
  return parts.length ? `Added: ${parts.join(', ')}` : 'Nothing was added'
}

function Middle({ children }: { children: ReactNode }) {
  return <div className="flex flex-1 items-center justify-center px-6 text-[13px] text-muted">{children}</div>
}

interface Deleting {
  id: number
  team: string
  versions: number
}

export default function App() {
  const [selection, setSelection] = useState<Selection>(readSelection)
  const [query, setQuery] = useState('')
  const [adding, setAdding] = useState(false)
  const [settings, setSettings] = useState(false)
  const [deleting, setDeleting] = useState<Deleting | null>(null)
  const [focused, setFocused] = useState<number | null>(null)
  const [scrollTo, setScrollTo] = useState<{ index: number; at: number } | null>(null)
  const [toast, setToast] = useState('')
  const [exporting, setExporting] = useState(false)
  const [folded, setFolded] = useState(() => safeStorage.getItem('list-folded') === '1')
  const split = useDefaultLayout({ id: 'review-split', storage: safeStorage, onlySaveAfterUserInteractions: true })

  const model = useModel()
  const sources = useSources()
  const list = useMaps(selection.source)
  const maps = useMemo(() => list.data ?? [], [list.data])
  const shown = useMemo(() => maps.filter(m => m.team.toLowerCase().includes(query.trim().toLowerCase())), [maps, query])
  const selectedId = maps.some(m => m.id === selection.map) ? selection.map : null
  const map = useMap(selectedId, selectedId === selection.map ? selection.version : null)
  const detail = map.data && map.data.id === selectedId ? map.data : undefined

  const doneCount = detail?.criteria.filter(c => c.status === 'done').length ?? 0
  useEffect(() => { void queryClient.invalidateQueries({ queryKey: [{ _id: 'listMaps' }] }) }, [doneCount])
  useEffect(() => {
    writeSelection({ ...selection, map: selectedId, version: selectedId === selection.map ? selection.version : null })
  }, [selection, selectedId])
  useEffect(() => {
    if (!toast) return
    const t = setTimeout(() => setToast(''), 3200)
    return () => clearTimeout(t)
  }, [toast])

  const select = useCallback((change: Partial<Selection>) => {
    setSelection(s => ({ ...s, ...change }))
    setFocused(null)
  }, [])

  const checks = useMutation({
    mutationFn: (versionId: number) => startChecks({ path: { versionId }, throwOnError: true }),
    onSuccess: () => { void refreshMaps() },
    onError: e => setToast(messageOf(e)),
  })

  const rename = useMutation({
    mutationFn: ({ mapId, team }: { mapId: number; team: string }) =>
      renameMap({ path: { mapId }, body: { team }, throwOnError: true }),
    onSuccess: () => refreshMaps(),
    onError: e => setToast(messageOf(e)),
  })

  const remove = useMutation({
    mutationFn: (mapId: number) => deleteMap({ path: { mapId }, throwOnError: true }),
    onSuccess: (_, mapId) => {
      setDeleting(null)
      setToast('The map was deleted')
      if (selection.map === mapId) select({ map: null, version: null })
      void refreshMaps()
    },
    onError: e => setToast(messageOf(e)),
  })

  async function copyFeedback(d: MapDetail) {
    const drafts: Partial<Record<CriterionId, Feedback | null>> = {}
    for (const c of CRITERIA) {
      const draft = reviews.draft(d.version.id, c.id)
      if (draft) drafts[c.id] = draft.feedback
    }
    const ok = await copyText(feedbackText(d, drafts))
    setToast(ok ? `Feedback for ${d.team} copied` : 'This browser did not allow copying. Try again, or use another browser.')
  }

  async function exportScoresFile() {
    setExporting(true)
    try {
      const { data, response } = await exportScores({ query: selection.source ? { source: selection.source } : undefined,
        parseAs: 'blob', throwOnError: true })
      const url = URL.createObjectURL(data as Blob)
      const a = document.createElement('a')
      a.href = url
      a.download = downloadName(response.headers.get('Content-Disposition'), 'sjm-scores.xlsx')
      document.body.append(a)
      a.click()
      a.remove()
      setTimeout(() => URL.revokeObjectURL(url), 10_000)
    } catch (e) {
      setToast(messageOf(e))
    } finally {
      setExporting(false)
    }
  }

  function added(result: ImportResult, source: string) {
    setToast(resultText(result))
    if (selection.source && selection.source !== source) select({ source: null })
    void refreshMaps()
  }

  const criterion = criterionInfo(selection.criterion)
  const view = detail?.criteria.find(c => c.criterion === selection.criterion)
  const at = CRITERIA.findIndex(c => c.id === selection.criterion)
  const mapAt = shown.findIndex(m => m.id === selectedId)
  const nextMap = mapAt >= 0 ? shown[mapAt + 1] : undefined
  const next = at >= 0 && at < CRITERIA.length - 1
    ? { label: `Next: ${CRITERIA[at + 1].name}`, go: () => select({ criterion: CRITERIA[at + 1].id }) }
    : nextMap ? { label: `Next map: ${nextMap.team}`, go: () => select({ map: nextMap.id, version: null, criterion: CRITERIA[0].id }) }
    : null
  const counts = {
    maps: maps.length,
    checked: maps.filter(x => x.status.kind === 'checked').length,
    reviewed: maps.filter(x => x.reviewed).length,
  }
  const toggleList = () => setFolded(f => {
    safeStorage.setItem('list-folded', f ? '0' : '1')
    return !f
  })

  let content: ReactNode
  if (list.error && !list.data) {
    content = <CannotReach message={messageOf(list.error)} onRetry={() => void list.refetch()} />
  } else if (list.isPending) {
    content = <Middle><Loader size={18} className="animate-spin" /></Middle>
  } else if (selectedId === null) {
    content = <Home maps={maps} filtered={selection.source !== null} onAdd={() => setAdding(true)}
                    onOpen={id => select({ map: id, version: null, criterion: CRITERIA[0].id })} />
  } else {
    content = (
      <Group orientation="horizontal" id="review-split" className="min-w-0 flex-1"
             defaultLayout={split.defaultLayout} onLayoutChanged={split.onLayoutChanged}
             resizeTargetMinimumSize={{ fine: 12, coarse: 28 }}>
        <Panel id="map" minSize="40%" className="flex h-full min-w-0 flex-col">
          {detail ? <>
            <MapHeader key={detail.id} detail={detail} canCopy={allChecked(detail)} onCopy={() => void copyFeedback(detail)}
                       onVersion={v => select({ version: v })}
                       onRename={team => rename.mutateAsync({ mapId: detail.id, team })}
                       onDelete={() => setDeleting({ id: detail.id, team: detail.team, versions: detail.versions.length })} />
            <CriterionPens detail={detail} active={selection.criterion} onPick={c => select({ criterion: c })} />
            <MapGrid grid={detail.grid} criterion={criterion} evidence={view?.result?.evidence ?? []} focused={focused}
                     scrollTo={scrollTo} />
          </> : map.error ? (
            <Middle>
              <span>{messageOf(map.error)}{' '}
                {selection.version !== null && <Button variant="ghost" onClick={() => select({ version: null })}>Show the latest version</Button>}
              </span>
            </Middle>
          ) : <Middle><Loader size={18} className="animate-spin" /></Middle>}
        </Panel>
        <Separator title="Drag to change the width of the panel. Double-click to reset it." aria-label="Width of the panel"
                   className="relative w-px bg-rule outline-none transition-colors data-[separator=active]:bg-ink/40 data-[separator=focus]:bg-ink/40 data-[separator=hover]:bg-ink/25" />
        <Panel id="review" defaultSize="380px" minSize="320px" maxSize="60%" groupResizeBehavior="preserve-pixel-size"
               className="h-full min-w-0">
          {detail && view
            ? <CriterionPanel key={`${detail.version.id}:${view.criterion}`} detail={detail} view={view} criterion={criterion} next={next}
                              onFocus={setFocused} onShowEvidence={i => { setFocused(i); setScrollTo({ index: i, at: Date.now() }) }}
                              onStartChecks={() => checks.mutate(detail.version.id)} />
            : <div className="h-full bg-surface" />}
        </Panel>
      </Group>
    )
  }

  return (
    <div className="flex h-full flex-col">
      <TopBar sources={sources.data ?? []} source={selection.source} onSource={s => select({ source: s, map: null, version: null })}
              counts={counts} onAdd={() => setAdding(true)} onExport={() => void exportScoresFile()} exporting={exporting}
              model={model.data} onSettings={() => setSettings(true)}
              home={selectedId === null} onHome={() => select({ map: null, version: null })} />
      <div className="flex min-h-0 flex-1">
        {(maps.length > 0 || query) && (
          <MapList maps={shown} selected={selectedId} onSelect={id => select({ map: id, version: null })}
                   onDelete={m => setDeleting({ id: m.id, team: m.team, versions: m.versionCount })} query={query}
                   onQuery={setQuery} folded={folded} onToggle={toggleList} loading={list.isPending} />
        )}
        {content}
      </div>

      <AddMapsDialog open={adding} onClose={() => setAdding(false)} sources={sources.data ?? []}
                     defaultSource={selection.source} onAdded={added} />
      <SettingsDialog open={settings} onClose={() => setSettings(false)} />
      <ConfirmDialog open={deleting !== null} title={`Delete ${deleting?.team ?? 'this map'}?`} confirm="Delete map"
                     busy={remove.isPending} onCancel={() => setDeleting(null)}
                     onConfirm={() => { if (deleting) remove.mutate(deleting.id) }}>
        {deleting && deleting.versions > 1 ? `All ${deleting.versions} versions of the map` : 'The map'}, its checks
        and your reviews are deleted. This cannot be undone.
      </ConfirmDialog>
      {toast && (
        <div role="status" className="fixed bottom-6 left-1/2 z-50 -translate-x-1/2 rounded-full bg-ink px-4 py-2 text-[13px] text-white shadow-[0_8px_24px_rgba(31,41,51,0.2)]">
          {toast}
        </div>
      )}
    </div>
  )
}
