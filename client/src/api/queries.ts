import { keepPreviousData, QueryClient, useQuery } from '@tanstack/react-query'
import {
  getMapOptions, getModelOptions, listMapsOptions, listSourcesOptions,
} from './generated/@tanstack/react-query.gen'
import type { MapDetail, MapSummary, ModelStatus } from '../lib/model'
import { isFailure } from './client'

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: (count, error) => !(isFailure(error) && error.status >= 400 && error.status < 500) && count < 2,
      refetchOnWindowFocus: true,
      staleTime: 2_000,
    },
  },
})

const busyMap = (m: MapSummary) => m.status.kind === 'waiting' || m.status.kind === 'checking'
const busyDetail = (d: MapDetail) => d.criteria.some(c => c.status === 'queued' || c.status === 'running')

export const useSources = () => useQuery({ ...listSourcesOptions(), staleTime: 30_000 })

// costs no tokens, but no need to ask the model server on every window focus
export const useModel = () => useQuery({ ...getModelOptions(), staleTime: 5 * 60_000, refetchOnWindowFocus: false })

export const setModel = (status: ModelStatus) => queryClient.setQueryData(getModelOptions().queryKey, status)

export const useMaps = (source: string | null) => useQuery({
  ...listMapsOptions(source ? { query: { source } } : undefined),
  placeholderData: keepPreviousData,
  refetchInterval: query => (query.state.data?.some(busyMap) ? 3_000 : 30_000),
})

export const useMap = (mapId: number | null, versionId: number | null) => useQuery({
  ...getMapOptions({ path: { mapId: mapId ?? 0 }, query: versionId ? { versionId } : undefined }),
  enabled: mapId !== null,
  placeholderData: previous => (previous && previous.id === mapId ? previous : undefined),
  refetchInterval: query => (query.state.data && busyDetail(query.state.data) ? 3_000 : false),
})

export const refreshMaps = () => queryClient.invalidateQueries({
  predicate: q => {
    const key = q.queryKey[0] as { tags?: readonly string[] } | undefined
    return Boolean(key?.tags?.includes('maps'))
  },
})

export function patchDetail(versionId: number, change: (detail: MapDetail) => MapDetail): void {
  queryClient.setQueriesData<MapDetail>({
    predicate: q => (q.queryKey[0] as { _id?: string } | undefined)?._id === 'getMap',
  }, old => (old && old.version.id === versionId ? change(old) : old))
}
