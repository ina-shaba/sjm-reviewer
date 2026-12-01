import { useSyncExternalStore } from 'react'
import { saveReview } from './generated/sdk.gen'
import type { CriterionId, Feedback, Review } from '../lib/model'
import { messageOf } from './client'
import { patchDetail, refreshMaps } from './queries'

export interface Draft {
  level: number | null
  note: string
  feedback: Feedback | null
}

export type SaveState = { status: 'idle' | 'waiting' | 'saving' | 'saved' } | { status: 'failed'; message: string }

const key = (versionId: number, criterion: CriterionId) => `${versionId}:${criterion}`

class ReviewSaver {
  private latest = new Map<string, Draft>()
  private unsent = new Map<string, Draft>()
  private timers = new Map<string, ReturnType<typeof setTimeout>>()
  private sending = new Set<string>()
  private states = new Map<string, SaveState>()
  private listeners = new Set<() => void>()
  private version = 0

  subscribe = (listener: () => void) => {
    this.listeners.add(listener)
    return () => { this.listeners.delete(listener) }
  }

  snapshot = () => this.version

  private changed() {
    this.version++
    this.listeners.forEach(l => l())
  }

  draft(versionId: number, criterion: CriterionId): Draft | undefined {
    return this.latest.get(key(versionId, criterion))
  }

  state(versionId: number, criterion: CriterionId): SaveState {
    return this.states.get(key(versionId, criterion)) ?? { status: 'idle' }
  }

  change(versionId: number, criterion: CriterionId, draft: Draft, now = false) {
    const k = key(versionId, criterion)
    this.latest.set(k, draft)
    this.unsent.set(k, draft)
    this.states.set(k, { status: 'waiting' })
    clearTimeout(this.timers.get(k))
    this.timers.set(k, setTimeout(() => this.send(versionId, criterion), now ? 0 : 700))
    this.changed()
  }

  retry(versionId: number, criterion: CriterionId) {
    const k = key(versionId, criterion)
    const draft = this.latest.get(k)
    if (draft) this.change(versionId, criterion, draft, true)
  }

  flushAll(keepalive = false) {
    for (const k of [...this.unsent.keys()]) {
      const [v, c] = k.split(':')
      this.send(Number(v), c as CriterionId, keepalive)
    }
  }

  private send(versionId: number, criterion: CriterionId, keepalive = false) {
    const k = key(versionId, criterion)
    clearTimeout(this.timers.get(k))
    this.timers.delete(k)
    if (this.sending.has(k)) return
    const draft = this.unsent.get(k)
    if (!draft) return
    this.unsent.delete(k)
    this.sending.add(k)
    this.states.set(k, { status: 'saving' })
    this.changed()
    saveReview({ path: { versionId, criterion }, body: { level: draft.level, note: draft.note, feedback: draft.feedback },
      throwOnError: true, keepalive })
      .then(({ data }) => {
        this.sending.delete(k)
        this.store(versionId, criterion, data)
        if (this.unsent.has(k)) {
          this.send(versionId, criterion)
        } else {
          this.latest.delete(k)
          this.states.set(k, { status: 'saved' })
          this.changed()
          void refreshMaps()
        }
      })
      .catch((e: unknown) => {
        this.sending.delete(k)
        if (!this.unsent.has(k)) this.unsent.set(k, this.latest.get(k) ?? draft)
        this.states.set(k, { status: 'failed', message: messageOf(e) })
        this.changed()
      })
  }

  private store(versionId: number, criterion: CriterionId, review: Review) {
    patchDetail(versionId, detail => ({
      ...detail,
      criteria: detail.criteria.map(c => (c.criterion === criterion ? { ...c, review } : c)),
    }))
  }
}

export const reviews = new ReviewSaver()

window.addEventListener('pagehide', () => reviews.flushAll(true))

export const useReviews = () => useSyncExternalStore(reviews.subscribe, reviews.snapshot)
