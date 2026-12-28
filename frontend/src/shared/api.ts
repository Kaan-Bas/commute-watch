import { queryOptions, useQuery, QueryClient } from '@tanstack/react-query'
import type { User, Commute, Page, RailEvent, Status, Report, Notice } from './models'

export const client = new QueryClient({
  defaultOptions: { queries: { retry: false, staleTime: 60000, refetchOnWindowFocus: true } },
})
export class ApiError extends Error {
  constructor(
    message: string,
    public status: number,
  ) {
    super(message)
  }
}
export function clearSession() {
  void client.cancelQueries({ queryKey: ['session'] })
  client.getMutationCache().clear()
  client.setQueryData(['session'], null)
}
async function request<T>(
  path: string,
  method: string,
  body?: unknown,
  headers?: Record<string, string>,
): Promise<T> {
  const r = await fetch('/api/v1' + path, {
    method,
    credentials: 'same-origin',
    headers: body === undefined ? headers : { ...headers, 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  }).catch(() => {
    throw new ApiError('Cannot reach CommuteWatch. Check your connection and try again.', 0)
  })
  if (!r.ok) {
    const problem = await r.json().catch(() => null)
    if (r.status === 401 && !path.startsWith('/auth/') && path !== '/users/me') clearSession()
    throw new ApiError(
      problem?.detail ||
        (r.status === 401 ? 'Sign in again to continue.' : 'Request failed. Please try again.'),
      r.status,
    )
  }
  return r.status === 204 ? (undefined as T) : r.json()
}
export const get = <T>(path: string) => request<T>(path, 'GET')
export async function write<T = void>(path: string, method: string, body?: unknown) {
  const csrf = await get<{ headerName: string; token: string }>('/auth/csrf')
  try {
    return await request<T>(path, method, body, { [csrf.headerName]: csrf.token })
  } catch (error) {
    if (error instanceof ApiError && [401, 403].includes(error.status) && path !== '/auth/login')
      await client.invalidateQueries({ queryKey: ['session'] })
    throw error
  }
}
export const session = queryOptions({
  queryKey: ['session'],
  queryFn: async () => {
    try {
      const next = await get<User>('/users/me')
      const previous = client.getQueryData<User | null>(['session'])
      if (previous && previous.id !== next.id)
        client.removeQueries({ predicate: (q) => q.queryKey[0] !== 'session' })
      return next
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) return null
      throw e
    }
  },
  staleTime: 30000,
})
export const resource = <T>(path: string) =>
  queryOptions({ queryKey: [path], queryFn: () => get<T>(path) })
export const commutes = queryOptions({
  queryKey: ['commutes'],
  queryFn: async () => {
    const items: Commute[] = []
    for (let page = 0; ; page++) {
      const res = await get<Page<Commute>>('/commutes?size=100&page=' + page)
      items.push(...res.items)
      if (page + 1 >= res.totalPages) return items
    }
  },
})
export const disruptions = resource<RailEvent[]>('/disruptions')
export const inbox = (page = 0) => resource<Page<Notice>>('/notifications?size=10&page=' + page)
export const monitoring = (id: string) => resource<Status>('/commutes/' + id + '/status')
export const analytics = (id = '', range = '') =>
  resource<Report>((id ? '/commutes/' + id + '/analytics' : '/analytics/overview') + range)
export function useUnread() {
  return useQuery({
    ...resource<{ count: number }>('/notifications/unread-count'),
    refetchInterval: 120000,
  })
}
export function refresh() {
  return client.invalidateQueries({
    predicate: (q) =>
      q.queryKey[0] === 'commutes' ||
      /^\/(commutes|analytics\/overview|notifications|alerts)/.test(String(q.queryKey[0])),
  })
}
export const features = {
  ...resource<{ simulator: boolean; scheduling: boolean }>('/features'),
  staleTime: Infinity,
}
