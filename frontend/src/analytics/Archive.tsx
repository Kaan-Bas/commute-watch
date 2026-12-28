import { useState, lazy, Suspense } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Database, CalendarRange } from 'lucide-react'
import type { Coverage, Report } from '../shared/models'
import { resource } from '../shared/api'
import { Empty, ErrorBox, Loading } from '../shared/ui'
import { date } from '../shared/time'
import { Stations, pairError, type PairValue } from '../travel/Stations'
import { Metrics } from './Metrics'

const Charts = lazy(() => import('./Charts'))
const coverageQuery = resource<Coverage>('/analytics/archive/coverage')
const display = (day: string) =>
  date(day + 'T12:00Z', { day: 'numeric', month: 'short', year: 'numeric' })

// Monthly archives use timetable dates. Include the latest month even if it is partial.
function recentStart(c: Coverage) {
  const start = new Date(c.to! + 'T00:00Z')
  start.setUTCMonth(start.getUTCMonth() - 2, 1)
  const first = start.toISOString().slice(0, 10)
  return c.from! > first ? c.from! : first
}

function attribution(compact = false) {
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
      ·{' '}
      {compact
        ? 'Aggregated history cannot predict or guarantee your journey.'
        : 'Filtered and aggregated service records, independent of your travel history.'}
    </small>
  )
}
export function Archive() {
  const data = useQuery(coverageQuery)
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
        <RouteReport coverage={data.data} key={data.data.stops} />
      )}
      {!data.data?.days && attribution()}
    </>
  )
}
function RouteReport({ coverage: c }: { coverage: Coverage }) {
  const [pair, setPair] = useState<PairValue>([
    c.stations.find((s) => s.code === 'ASD') ?? null,
    c.stations.find((s) => s.code === 'UT') ?? null,
  ])
  const [to, setTo] = useState(c.to!)
  const [from, setFrom] = useState(() => recentStart(c))
  const message = pairError(pair)
  const valid = !!from && !!to && from <= to && from >= c.from! && to <= c.to!
  return (
    <>
      <section className="card stack archive">
        <div className="bar wrap">
          <h2 className="flex items-center gap-2">
            <Database />
            Train archive
          </h2>
          <small className="inline-flex flex-wrap items-center gap-2">
            <CalendarRange />
            {display(c.from!)} – {display(c.to!)} · {c.days} service days
            <span>· {c.stops.toLocaleString('en-GB')} imported stops</span>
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
        <p role="alert">Select a start and end date in order within the imported period.</p>
      ) : message ? (
        <p>{message}</p>
      ) : (
        <RouteResults pair={pair} from={from} to={to} />
      )}
    </>
  )
}

export function RoutePerformance({ pair, compact = false }: { pair: PairValue; compact?: boolean }) {
  const { data: c, error } = useQuery({ ...coverageQuery, enabled: !pairError(pair) })
  if (pairError(pair)) return null
  return (
    <section
      className={compact ? 'flex flex-col gap-3' : 'stack'}
      aria-label="Historical route performance"
    >
      <div>
        <h2>{compact ? 'Historical performance' : 'Historical Route Performance'}</h2>
        <p>
          {!compact && (
            <>
              {pair[0]!.name} → {pair[1]!.name} ·{' '}
            </>
          )}
          Direct services only
        </p>
      </div>
      {error ? (
        <p role="status">Historical coverage is temporarily unavailable.</p>
      ) : !c ? (
        <p role="status">Loading railway archive…</p>
      ) : !c.days || !c.from || !c.to ? (
        <p>No railway archive loaded.</p>
      ) : (
        <RouteResults
          pair={pair}
          from={recentStart(c)}
          to={c.to}
          mode={compact ? 'compact' : 'details'}
        />
      )}
      {attribution(compact)}
    </section>
  )
}

function RouteResults({
  pair,
  from,
  to,
  mode = 'archive',
}: {
  pair: PairValue
  from: string
  to: string
  mode?: 'archive' | 'compact' | 'details'
}) {
  const params = new URLSearchParams({ origin: pair[0]!.code, destination: pair[1]!.code, from, to })
  const { data: r, error } = useQuery(resource<Report>('/analytics/archive?' + params))
  const compact = mode === 'compact'
  const period = display(from) + ' – ' + display(to)
  if (error) return <p role="status">Historical route statistics are temporarily unavailable.</p>
  if (!r) return <p role="status">Loading historical performance…</p>
  if (!r.metrics.journeys)
    return (
      <div>
        <h3>No direct services found</h3>
        <p>{period} · Transfers are excluded. Archive coverage may have gaps.</p>
      </div>
    )
  return (
    <>
      <div className="bar wrap">
        {mode === 'archive' && <h2>Direct services</h2>}
        <small>
          {mode !== 'archive' && period + ' · '}
          {r.trends.daily.length} days with matches · {r.metrics.delaySamples} arrival measurements{' '}
          {r.metrics.delaySamples < 10 ? '· Limited coverage' : ''}
        </small>
      </div>
      <Metrics report={r} full={!compact} compact={compact} />
      {!compact && (
        <>
          {r.metrics.delaySamples ? (
            <Suspense fallback={<Loading />}>
              <Charts report={r} />
            </Suspense>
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
