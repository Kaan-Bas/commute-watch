import { useMutation, useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { useState } from 'react'
import { Bell, Check, CheckCheck, Clock3, TriangleAlert, CloudRain, ChevronRight } from 'lucide-react'
import { inbox, client, useUnread, write } from '../shared/api'
import { Title, Loading, Empty, ErrorBox, Pager, Badge } from '../shared/ui'
import type { Notice } from '../shared/models'
import { date, pretty } from '../shared/time'
export function Messages({ compact = false }: { compact?: boolean }) {
  const [page, setPage] = useState(0)
  const q = useQuery({ ...inbox(page), refetchInterval: 120000 })
  const mark = useMark()
  if (q.error) return <ErrorBox error={q.error} />
  if (!q.data) return <Loading />
  if (!q.data.items.length)
    return (
      <Empty>
        <Bell />
        No notifications yet
      </Empty>
    )
  return (
    <>
      <ErrorBox error={mark.error} />
      {q.data.items.slice(0, compact ? 3 : 10).map((n: Notice) => {
        const Icon =
          n.type === 'DELAY' ? Clock3 : ['RAIN', 'WIND'].includes(n.type) ? CloudRain : TriangleAlert
        const resolved = n.transition === 'RESOLVED'
        return (
          <article className="message" key={n.id}>
            <div
              className={'symbol ' + (resolved ? 'green' : n.severity === 'SEVERE' ? 'red' : 'amber')}
            >
              {resolved ? <Check /> : <Icon />}
            </div>
            <div className="grow min-w-0">
              <Link className="message-title" to={'/commutes/' + n.commuteId}>
                {!n.readAt && <i />}
                {n.title}
              </Link>
              {!compact && <p>{n.message}</p>}
              <div className="flex flex-wrap gap-2 items-center mt-2">
                <small>{date(n.createdAt)}</small>
                {!compact && (
                  <>
                    <Badge value={resolved ? 'RESOLVED' : n.severity} />
                    <small>
                      {pretty(n.type)} · {pretty(n.transition)} · {n.readAt ? 'Read' : 'Unread'}
                    </small>
                  </>
                )}
              </div>
            </div>
            {!compact && !n.readAt ? (
              <button className="btn" disabled={mark.isPending} onClick={() => mark.mutate(n.id)}>
                <Check />
                Mark as read
              </button>
            ) : (
              <Link aria-label="Open commute" to={'/commutes/' + n.commuteId}>
                <ChevronRight />
              </Link>
            )}
          </article>
        )
      })}
      {!compact && <Pager page={page} pages={q.data.totalPages} change={setPage} />}
    </>
  )
}
function useMark() {
  return useMutation({
    mutationFn: (id: string) => write('/notifications/' + (id ? id + '/read' : 'read-all'), 'PATCH'),
    onSuccess: () =>
      client.invalidateQueries({ predicate: (q) => String(q.queryKey[0]).startsWith('/notifications') }),
  })
}
export function Notifications() {
  const mark = useMark()
  const count = useUnread()
  return (
    <>
      <Title
        title="Notifications"
        subtitle={
          count.data ? count.data.count + ' unread notifications' : 'Updates from monitored commutes'
        }
        action={
          <button
            className="btn"
            disabled={!count.data?.count || mark.isPending}
            onClick={() => mark.mutate('')}
          >
            <CheckCheck />
            Mark all as read
          </button>
        }
      />
      <ErrorBox error={count.error || mark.error} />
      <section className="card">
        <Messages />
      </section>
    </>
  )
}
