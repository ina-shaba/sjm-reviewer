import { client } from './generated/client.gen'

// the server refuses changes without this header
export const APP_HEADER = { 'X-Requested-With': 'sjm-reviewer' }

export interface ApiFailure {
  message: string
  status: number
}

export const isFailure = (e: unknown): e is ApiFailure =>
  typeof e === 'object' && e !== null && typeof (e as ApiFailure).message === 'string' && typeof (e as ApiFailure).status === 'number'

export const messageOf = (e: unknown): string =>
  isFailure(e) ? e.message : 'Something went wrong. Try again.'

function toFailure(error: unknown, response: Response | undefined): unknown {
  if (error instanceof DOMException && error.name === 'AbortError') return error
  if (!response) return { message: 'The server cannot be reached. Check the connection, then try again.', status: 0 }
  const message = typeof error === 'object' && error !== null && typeof (error as { message?: unknown }).message === 'string'
    ? (error as { message: string }).message
    : response.status >= 500 ? 'Something went wrong on the server. Try again.' : `The request failed (${response.status}).`
  return { message, status: response.status }
}

client.setConfig({ baseUrl: '/', headers: APP_HEADER })
client.interceptors.error.use((error, response) => toFailure(error, response))

export function downloadName(header: string | null, fallback: string): string {
  const m = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i.exec(header ?? '')
  return m ? decodeURIComponent(m[1]) : fallback
}
