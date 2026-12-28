import { useEffect, useState } from 'react'
import { useMutation, useQuery, skipToken } from '@tanstack/react-query'
import { Radar } from 'lucide-react'
import { write, client } from '../shared/api'
import { ErrorBox } from '../shared/ui'
import { date, number } from '../shared/time'
import type { Commute, Preview } from '../shared/models'
import { AssessmentView } from './Status'

export function ManualPanel({ list, initial }: { list: Commute[]; initial?: string }) {
  const [id, set] = useState(initial)
  const commute = list.find((c) => c.id === id) ?? list[0]
  return (
    <section className="card stack">
      <ManualCheck
        key={commute.id}
        commute={commute}
        selector={
          list.length > 1 ? (
            <select
              aria-label="Commute to check"
              value={commute.id}
              onChange={(e) => set(e.target.value)}
            >
              {list.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          ) : undefined
        }
      />
    </section>
  )
}

export function ManualCheck({ commute: c, selector }: { commute: Commute; selector?: React.ReactNode }) {
  const key = ['manual', c.id, c.origin.code, c.destination.code, c.delayThresholdMinutes]
  const cached = useQuery<Preview>({ queryKey: key, queryFn: skipToken, gcTime: 60000 })
  const check = useMutation({
    mutationFn: () => write<Preview>('/commutes/' + c.id + '/check', 'POST'),
    onSuccess: (data) => {
      client.setQueryData(key, data)
      setNow(Date.now())
    },
  })
  const [now, setNow] = useState(Date.now)
  const remaining = Math.max(0, Math.ceil((cached.dataUpdatedAt + 60000 - now) / 1000))
  const cooling = remaining > 0
  useEffect(() => {
    if (!cooling) return
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [cooling])
  const r = cached.data
  return (
    <div className="stack">
      <div className="bar wrap">
        <div>
          <h2>Live check</h2>
          <p>
            {c.origin.code} → {c.destination.code} · No alerts or history saved
          </p>
        </div>
        {selector && <div>{selector}</div>}
        <button
          className="btn primary"
          disabled={check.isPending || remaining > 0}
          onClick={() => check.mutate()}
        >
          <Radar />
          {check.isPending
            ? 'Checking…'
            : remaining
              ? 'Check again in ' + remaining + 's'
              : 'Check commute now'}
        </button>
      </div>
      <ErrorBox error={check.error} />
      {r && (
        <>
          <AssessmentView
            result={r.assessment}
            origin={c.origin.name}
            destination={c.destination.name}
            label={cooling ? 'Manual snapshot' : 'Previous manual snapshot'}
          />
          {!!r.connections.length && (
            <div>
              <h2>{cooling ? 'Upcoming connections' : 'Connections at check time'}</h2>
              {r.connections.map((j, i) => (
                <div className="row wrap" key={i}>
                  <strong>
                    {date(j.plannedDeparture)} → {date(j.plannedArrival)}
                  </strong>
                  <span>
                    {j.cancelled
                      ? 'Cancelled'
                      : j.delayMinutes == null
                        ? 'Delay unknown'
                        : number(Math.max(0, j.delayMinutes), ' min delay')}
                  </span>
                </div>
              ))}
            </div>
          )}
        </>
      )}
    </div>
  )
}
