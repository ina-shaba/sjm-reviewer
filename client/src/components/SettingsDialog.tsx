import * as Dialog from '@radix-ui/react-dialog'
import { useMutation } from '@tanstack/react-query'
import { CircleAlert, CircleCheck, Loader, X } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { messageOf } from '../api/client'
import { deleteModelKey, saveModel, tryModelServer } from '../api/generated/sdk.gen'
import { refreshMaps, setModel, useModel } from '../api/queries'
import { cn } from '../lib/cn'
import { shortDate } from '../lib/dates'
import type { ModelOffer } from '../lib/model'
import { ConfirmDialog } from './ConfirmDialog'
import { Button } from './ui/button'

const OTHER = 'other'

const EVALUATED = ['openai/gpt-oss-20b', 'openai/gpt-oss-120b']

const address = (url: string) => url.trim().replace(/\/+$/, '')
const same = (a: string, b: string) => address(a).toLowerCase() === address(b).toLowerCase()
const hostOf = (url: string) => address(url).replace(/^https?:\/\//i, '').split('/')[0]

const pick = (models: string[], current: string) =>
  (models.includes(current) ? current : EVALUATED.find(m => models.includes(m)) ?? models[0] ?? current)

function keyText(source: string, ending?: string | null, savedAt?: string | null): string | null {
  if (source === 'app') return `Saved here${savedAt ? ` on ${shortDate(savedAt)}` : ''}${ending ? `, ends in …${ending}` : ''}.`
  return source === 'server' ? 'The key from the server’s settings (LLM_API_KEY).' : null
}

const field = 'h-8 min-w-0 rounded-control border border-rule bg-surface px-2.5 text-[13px] outline-none placeholder:text-faint focus:border-rule-strong'

export function SettingsDialog({ open, onClose }: { open: boolean; onClose: () => void }) {
  const model = useModel()
  const m = model.data
  const [ready, setReady] = useState(false)
  const [option, setOption] = useState('')
  const [other, setOther] = useState('')
  const [key, setKey] = useState('')
  const [chosen, setChosen] = useState('')
  const [offer, setOffer] = useState<ModelOffer | null>(null)
  const [asking, setAsking] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState<string | null>(null)
  const [removing, setRemoving] = useState(false)
  const asked = useRef(0)

  useEffect(() => {
    if (!open) return
    setReady(false); setKey(''); setOffer(null); setError(null); setDone(null)
    void model.refetch()
  }, [open])

  useEffect(() => {
    if (!open || ready || !m || model.isFetching) return
    const preset = m.servers.find(s => same(s.baseUrl, m.baseUrl))
    setOption(preset ? preset.baseUrl : OTHER)
    setOther(preset ? '' : m.baseUrl)
    setChosen(m.model)
    setReady(true)
  }, [open, ready, m, model.isFetching])

  const baseUrl = option === OTHER ? address(other) : option
  const preset = m?.servers.find(s => s.baseUrl === option)
  const inUse = Boolean(m && baseUrl && same(baseUrl, m.baseUrl))
  const newKey = key.trim()

  useEffect(() => {
    const n = ++asked.current
    setOffer(null)
    if (!ready || !baseUrl || (inUse && !newKey)) {
      setAsking(false)
      return
    }
    setAsking(true)
    const t = setTimeout(() => {
      tryModelServer({ body: { baseUrl, key: newKey || null }, throwOnError: true })
        .then(({ data }) => {
          if (n !== asked.current) return
          setOffer(data)
          setChosen(c => pick(data.models, c))
        })
        .catch((e: unknown) => {
          if (n !== asked.current) return
          setOffer({ server: hostOf(baseUrl), connected: false, message: messageOf(e), models: [], keySource: 'none' })
        })
        .finally(() => { if (n === asked.current) setAsking(false) })
    }, newKey || option === OTHER ? 600 : 0)
    return () => clearTimeout(t)
  }, [ready, baseUrl, newKey, inUse, option])

  const save = useMutation({
    mutationFn: () => saveModel({ body: { baseUrl, model: chosen.trim(), key: newKey || null }, throwOnError: true }),
    onSuccess: ({ data }) => {
      setModel(data)
      setChosen(data.model)
      setKey(''); setError(null); setDone('Saved.')
      void refreshMaps()
    },
    onError: e => { setDone(null); setError(messageOf(e)) },
  })

  const remove = useMutation({
    mutationFn: () => deleteModelKey({ throwOnError: true }),
    onSuccess: ({ data }) => {
      setModel(data)
      setRemoving(false); setError(null); setDone('The saved key is removed.')
    },
    onError: e => { setRemoving(false); setDone(null); setError(messageOf(e)) },
  })

  function chooseServer(next: string) {
    setOption(next)
    setError(null); setDone(null)
    if (m && same(next, m.baseUrl)) setChosen(m.model)
  }

  const answer = offer ?? (inUse && m ? { connected: m.connected, message: m.message ?? null, models: m.models,
    keySource: m.keySource, keyEnding: m.keyEnding ?? null } : null)
  const models = answer?.models ?? []
  const changed = !inUse || newKey !== '' || chosen.trim() !== m?.model
  const canSave = ready && Boolean(baseUrl) && chosen.trim() !== '' && changed && !asking && !save.isPending
  const showKey = option === OTHER || Boolean(preset?.needsKey)
  const keyLine = newKey ? null
    : keyText(answer?.keySource ?? 'none', answer?.keyEnding, inUse ? m?.keySavedAt : null)

  function submit(e: FormEvent) {
    e.preventDefault()
    if (canSave) save.mutate()
  }

  let state: ReactNode
  if (!ready) {
    state = model.error && !m
      ? <p className="flex items-start gap-2 text-danger"><CircleAlert size={14} className="mt-0.5 shrink-0" /> {messageOf(model.error)}</p>
      : <p className="flex items-center gap-2 text-muted"><Loader size={14} className="animate-spin" /> Asking the model server…</p>
  } else if (!baseUrl) {
    state = <p className="text-muted">Type the server’s address, for example http://localhost:11434/v1.</p>
  } else if (asking) {
    state = <p className="flex items-center gap-2 text-muted"><Loader size={14} className="animate-spin" /> Asking {hostOf(baseUrl)}…</p>
  } else if (answer?.connected) {
    state = (
      <p className="flex items-start gap-2"><CircleCheck size={14} className="mt-0.5 shrink-0 text-tradeoffs-ink" />
        {inUse && !newKey ? 'Connected. The server accepts the key and offers the model.'
          : `Connected. ${preset?.name ?? hostOf(baseUrl)} offers ${models.length} ${models.length === 1 ? 'model' : 'models'}.`}
      </p>
    )
  } else if (answer) {
    state = <p className="flex items-start gap-2 text-warn-ink"><CircleAlert size={14} className="mt-0.5 shrink-0" /> {answer.message ?? 'The model server does not answer.'}</p>
  }

  return (
    <>
      <Dialog.Root open={open} onOpenChange={o => { if (!o) onClose() }}>
        <Dialog.Portal>
          <Dialog.Overlay className="fixed inset-0 z-40 bg-ink/25" />
          <Dialog.Content aria-describedby="settings-description"
            className="fixed top-1/2 left-1/2 z-50 max-h-[calc(100vh-32px)] w-[520px] max-w-[calc(100vw-32px)] -translate-x-1/2 -translate-y-1/2 overflow-y-auto rounded-panel border border-rule bg-surface p-6 shadow-[0_16px_48px_rgba(31,41,51,0.16)] outline-none">
            <div className="flex items-start justify-between gap-4">
              <Dialog.Title className="text-[17px] font-semibold tracking-[-0.01em]">Settings</Dialog.Title>
              <Dialog.Close className="rounded-control p-1 text-muted hover:bg-hover" aria-label="Close"><X size={16} /></Dialog.Close>
            </div>
            <p id="settings-description" className="mt-1 text-[13px] text-muted">
              {m ? <>The checks use <span className="font-semibold text-ink">{m.model}</span> on {m.server}.</>
                : 'The model the checks use, its server and its key.'}
            </p>

            <form onSubmit={submit}>
              <fieldset className="mt-5" disabled={!ready}>
                <legend className="text-[13px] font-semibold">Model server</legend>
                <div className="mt-2 space-y-1.5">
                  {m?.servers.map(s => (
                    <label key={s.baseUrl} className={cn('flex cursor-pointer items-center gap-2.5 rounded-control border px-3 py-2 text-[13px]',
                      option === s.baseUrl ? 'border-rule-strong bg-paper' : 'border-rule hover:bg-hover')}>
                      <input type="radio" name="model-server" checked={option === s.baseUrl} onChange={() => chooseServer(s.baseUrl)}
                             className="accent-ink" />
                      <span className="font-semibold">{s.name}</span>
                      <span className="min-w-0 truncate text-muted">{hostOf(s.baseUrl)}</span>
                    </label>
                  ))}
                  <label className={cn('flex min-h-[38px] cursor-pointer items-center gap-2.5 rounded-control border px-3 py-1 text-[13px]',
                    option === OTHER ? 'border-rule-strong bg-paper' : 'border-rule hover:bg-hover')}>
                    <input type="radio" name="model-server" checked={option === OTHER} onChange={() => chooseServer(OTHER)}
                           className="accent-ink" />
                    <span className="shrink-0 font-semibold">Another server</span>
                    {option === OTHER && (
                      <input value={other} autoFocus spellCheck={false} aria-label="Address of the server"
                             placeholder="https://…/v1" onChange={e => { setOther(e.target.value); setError(null); setDone(null) }}
                             className={cn(field, 'h-7 flex-1')} />
                    )}
                  </label>
                </div>
              </fieldset>

              {showKey && (
                <div className="mt-5">
                  <h3 className="text-[13px] font-semibold">Key</h3>
                  {keyLine && (
                    <div className="mt-1 flex min-h-8 items-center justify-between gap-3 text-[13px] text-muted">
                      <span>{keyLine}</span>
                      {inUse && m?.keySource === 'app' && <Button variant="ghost" onClick={() => setRemoving(true)}>Remove</Button>}
                    </div>
                  )}
                  <input type="password" value={key} aria-label="New key" autoComplete="off" spellCheck={false} disabled={!ready}
                         placeholder={answer?.keySource === 'app' ? 'Paste a new key' : 'Paste the key'}
                         onChange={e => { setKey(e.target.value); setError(null); setDone(null) }}
                         className={cn(field, 'mt-2 w-full')} />
                </div>
              )}

              <div className="mt-5">
                <label htmlFor="settings-model" className="text-[13px] font-semibold">Model</label>
                {models.length > 0 ? (
                  <select id="settings-model" value={chosen} disabled={!ready} onChange={e => { setChosen(e.target.value); setError(null); setDone(null) }}
                          className={cn(field, 'mt-2 w-full')}>
                    {!models.includes(chosen) && chosen && <option value={chosen}>{chosen}</option>}
                    {models.map(id => <option key={id} value={id}>{id}</option>)}
                  </select>
                ) : (
                  <input id="settings-model" value={chosen} disabled={!ready} spellCheck={false} placeholder="for example openai/gpt-oss-20b"
                         onChange={e => { setChosen(e.target.value); setError(null); setDone(null) }}
                         className={cn(field, 'mt-2 w-full')} />
                )}
                <p className="mt-1.5 text-[12px] text-faint">The thesis evaluated openai/gpt-oss-20b in LM Studio and openai/gpt-oss-120b on Logos.</p>
              </div>

              <div className="mt-5 rounded-control border border-rule bg-paper px-3 py-2.5 text-[13px] leading-snug" aria-live="polite">
                {state}
              </div>
              {error && <p role="alert" className="mt-2 flex items-start gap-1 text-[12.5px] text-danger"><CircleAlert size={13} className="mt-0.5 shrink-0" /> {error}</p>}
              {done && !error && <p className="mt-2 text-[12.5px] text-tradeoffs-ink">{done}</p>}
              <p className="mt-3 text-[12px] leading-relaxed text-faint">
                The settings are tried before they’re saved. A key stays on the server and only goes to the server it was
                saved for; the app never shows it again, only its last four characters.
              </p>

              <div className="mt-5 flex justify-end gap-2">
                <Button variant="ghost" onClick={onClose}>Close</Button>
                <Button type="submit" variant="primary" disabled={!canSave}>
                  {save.isPending && <Loader size={14} className="animate-spin" />} Save
                </Button>
              </div>
            </form>
          </Dialog.Content>
        </Dialog.Portal>
      </Dialog.Root>
      <ConfirmDialog open={removing} title="Remove the saved key?" confirm="Remove key" busy={remove.isPending}
                     onCancel={() => setRemoving(false)} onConfirm={() => remove.mutate()}>
        The checks on {m?.server ?? 'this server'} then use the key from the server’s settings, if it has one for it.
        Otherwise they fail until you save a key here again.
      </ConfirmDialog>
    </>
  )
}
