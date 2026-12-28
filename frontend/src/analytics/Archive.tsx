import { useState, type ComponentType } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Database, CalendarRange } from 'lucide-react'
import type { Coverage, Report } from '../shared/models'
import { resource } from '../shared/api'
import { Empty, ErrorBox, Loading } from '../shared/ui'
import { date, shift } from '../shared/time'
import { Stations, pairError, type PairValue } from '../travel/Stations'
import { Metrics } from './Metrics'

type Props = { charts: ComponentType<{ report: Report }> }
function attribution() {
  return (
    <small>
      Source ·{' '}
      <a className="link" href="https://www.rijdendetreinen.nl/open-data/treinarchief">
        Rijden de Treinen
      </a>{' '}
      ·{' '}
      <a className="link" href="https://creativecommons.org/licenses/by/4.0/">
        CC BY 4.0
      </a>{' '}
      · Filtered and aggregated service records, independent of your travel history.
    </small>
  )
}
export function Archive(props: Props) {
  const data = useQuery({ ...resource<Coverage>('/analytics/archive/coverage'), staleTime: 300000 })
  return (
    <>
      {data.error ? (
        <ErrorBox error={data.error} />
      ) : !data.data ? (
        <Loading />
      ) : !data.data.days ? (
        <section className="card">
          <Empty>
            <Database />
            <h2>No railway archive loaded</h2>Import a Rijden de Treinen CSV or Gzip file using the
            command in the demo guide. No personal journeys are needed.
          </Empty>
        </section>
      ) : (
        <RouteReport {...props} coverage={data.data} key={data.data.stops} />
      )}
      {!data.data?.days && attribution()}
    </>
  )
}
function RouteReport({ coverage: c, charts: Charts }: Props & { coverage: Coverage }) {
  const [pair, setPair] = useState<PairValue>([
    c.stations.find((s) => s.code === 'ASD') ?? null,
    c.stations.find((s) => s.code === 'UT') ?? null,
  ])
  const [to, setTo] = useState(c.to!)
  const [from, setFrom] = useState(c.from! < shift(to, -29) ? shift(to, -29) : c.from!)
  const message = pairError(pair)
  const valid =
    !!from &&
    !!to &&
    from <= to &&
    from >= c.from! &&
    to <= c.to! &&
    Date.parse(to) - Date.parse(from) < 366 * 86400000
  const params = new URLSearchParams({
    origin: pair[0]?.code ?? '',
    destination: pair[1]?.code ?? '',
    from,
    to,
  })
  const q = useQuery({ ...resource<Report>('/analytics/archive?' + params), enabled: !message && valid })
  const r = q.data
  const display = (day: string) =>
    date(day + 'T12:00Z', { day: 'numeric', month: 'short', year: 'numeric' })
  return (
    <>
      <section className="card stack archive">
        <div className="bar">
          <h2 className="flex items-center gap-2">
            <Database />
            Train archive
          </h2>
          <small className="inline-flex items-center gap-2">
            <CalendarRange />
            {display(c.from!)} – {display(c.to!)} · {c.days} service days
          </small>
        </div>
        <Stations catalogue={c.stations} pair={pair} set={setPair} />
        <div className="filters">
          <label>
            Start date
            <input
              type="date"
              min={c.from!}
              max={c.to!}
              value={from}
              onChange={(e) => setFrom(e.target.value)}
            />
          </label>
          <label>
            End date
            <input
              type="date"
              min={c.from!}
              max={c.to!}
              value={to}
              onChange={(e) => setTo(e.target.value)}
            />
          </label>
        </div>
        {attribution()}
      </section>
      {!valid ? (
        <p role="alert">Select 1–366 days within the imported period.</p>
      ) : message ? (
        <p>{message}</p>
      ) : q.error ? (
        <ErrorBox error={q.error} />
      ) : !r ? (
        <Loading />
      ) : !r.metrics.journeys ? (
        <Empty>
          <h2>No direct services found</h2>Try swapping stations or selecting a different period.
          Transfers are excluded.
        </Empty>
      ) : (
        <>
          <div className="bar wrap">
            <h2>Direct services</h2>
            <p>
              {r.trends.daily.length} days with matches · {r.metrics.delaySamples} arrival measurements{' '}
              {r.metrics.delaySamples < 10 ? '· Limited coverage' : ''}
            </p>
          </div>
          <Metrics report={r} full />
          {r.metrics.delaySamples ? (
            <Charts report={r} />
          ) : (
            <Empty>No arrival delays were recorded for these services.</Empty>
          )}
          <details className="card">
            <summary>How archive metrics work</summary>
            <p className="mt-4">
              Each service counts once on its timetable date. On time means zero or early arrival among
              known, non-cancelled arrivals. Cancellations use known service and endpoint flags.
              Reliability is the share arriving within five minutes among measured arrivals and reported
              cancellations. Unknowns are excluded. This archive is based on railway reports and may
              contain gaps.
            </p>
          </details>
        </>
      )}
    </>
  )
}
