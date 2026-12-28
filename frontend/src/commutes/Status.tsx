import { useQuery } from '@tanstack/react-query'
import { CloudSun, Lightbulb, TrainFront } from 'lucide-react'
import type { Commute, Forecast, Assessment } from '../shared/models'
import { monitoring, features } from '../shared/api'
import { Badge, ErrorBox, Loading } from '../shared/ui'
import { number, time, pretty, date } from '../shared/time'

function Weather({ station, f }: { station: string; f: Forecast }) {
  return (
    <div>
      <strong className="flex items-center gap-2">
        <CloudSun size={18} />
        {station}
      </strong>
      {f.retrievedAt ? (
        <>
          <p>
            {number(f.temperatureC, '°C')} · {number(f.precipitationMm, ' mm')} ·{' '}
            {number(f.precipitationProbabilityPercent, '%')} chance
          </p>
          <p>
            Wind {number(f.windKmh, ' km/h')} · Gusts {number(f.gustsKmh, ' km/h')}
          </p>
          <small>
            Hour ending {date(f.hourEnding)} · {pretty(f.state)}
          </small>
        </>
      ) : (
        <p>Forecast · {pretty(f.state)}</p>
      )}
    </div>
  )
}
export function Current({ commute: c, compact = false }: { commute: Commute; compact?: boolean }) {
  const scheduling = useQuery(features).data?.scheduling
  const q = useQuery({ ...monitoring(c.id), refetchInterval: 180000 })
  if (q.error) return <ErrorBox error={q.error} />
  if (!q.data) return <Loading />
  const a = q.data.latest?.assessment
  if (!a)
    return (
      <p>
        {scheduling === false
          ? 'Scheduled checks are off in this environment. Use the live check above.'
          : c.active && c.schedule.enabled
            ? 'No observations yet. Checks run during your monitoring window.'
            : 'Monitoring paused.'}
      </p>
    )
  if (q.data.freshness === 'STALE')
    return <p>Last checked {date(a.observedAt)} · Stale data. Waiting for the next scheduled check.</p>
  return (
    <AssessmentView
      result={a}
      origin={c.origin.name}
      destination={c.destination.name}
      label={pretty(q.data.freshness)}
      target={!compact}
    />
  )
}
export function AssessmentView({
  result: a,
  origin,
  destination,
  label,
  target = false,
}: {
  result: Assessment
  origin: string
  destination: string
  label: string
  target?: boolean
}) {
  const j = a.journey
  const d = a.details
  return (
    <div className="stack">
      <div className="flex flex-wrap gap-3 items-center">
        <Badge value={a.condition} />
        <small>
          {label} · Checked {date(a.observedAt)}
        </small>
      </div>
      {!target ? null : <p>Scheduled target · {date(a.targetTime)}</p>}
      {j && (
        <div className="flex items-center gap-3">
          <TrainFront />
          <div>
            Planned {time(j.plannedDeparture)} → {time(j.plannedArrival)}{' '}
            <p>
              Estimated {time(j.estimatedDeparture)} → {time(j.estimatedArrival)} ·{' '}
              {j.cancelled
                ? 'Cancelled'
                : j.delayMinutes == null
                  ? 'Delay unknown'
                  : number(Math.max(j.delayMinutes, 0), ' min delay')}
            </p>
          </div>
        </div>
      )}
      {d.warnings.map((w, i) => (
        <div className="tip" key={i}>
          <strong>{w.title}</strong>
          <p>{w.description}</p>
        </div>
      ))}
      {d.recommendations.map((text, i) => (
        <div key={i} className="tip advice">
          <Lightbulb />
          {text}
        </div>
      ))}
      <div className="weather">
        <Weather station={origin} f={d.weather.origin} />
        <Weather station={destination} f={d.weather.destination} />
      </div>
      {d.limitations.length > 0 && <p>{d.limitations.join(' ')}</p>}
    </div>
  )
}
