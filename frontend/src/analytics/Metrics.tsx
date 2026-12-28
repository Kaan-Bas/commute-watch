import { CalendarCheck, Clock3, Timer, ShieldCheck, CircleOff, TriangleAlert } from 'lucide-react'
import type { Report } from '../shared/models'
import { number } from '../shared/time'
export function Metrics({
  report,
  full = false,
  compact = false,
}: {
  report: Report
  full?: boolean
  compact?: boolean
}) {
  const m = report.metrics
  const archive = report.evidence === 'ARCHIVE'
  const sample = archive ? ' arrivals' : ' estimates'
  const tiles = [
    [
      archive ? 'Train services' : 'Journeys',
      m.journeys,
      CalendarCheck,
      'gold',
      archive ? 'Direct services' : 'Unique departures',
    ],
    ['Avg. delay', number(m.averageDelay, ' min'), Timer, 'amber', m.delaySamples + sample],
    ['On time', number(m.onTimePercent, '%'), Clock3, 'green', m.delaySamples + sample],
    [
      'Reliability',
      number(m.reliabilityPercent, '%'),
      ShieldCheck,
      'violet',
      m.reliabilitySamples + (archive ? ' services' : ' journeys'),
    ],
    ['Max. delay', number(m.maximumDelay, ' min'), Timer, 'gold', m.delaySamples + sample],
    [
      'Cancellations',
      number(m.cancellationPercent, '%'),
      CircleOff,
      'red',
      m.cancellations + ' of ' + m.cancellationSamples + ' known',
    ],
    [
      'Disruptions',
      number(m.disruptionPercent, '%'),
      TriangleAlert,
      'amber',
      m.disruptions + ' of ' + m.railSamples + ' assessed',
    ],
  ] as const
  const visible = compact
    ? [tiles[1], tiles[2], tiles[5]]
    : tiles.slice(full && !archive ? 1 : 0, full ? (archive ? 6 : 7) : 4)
  return (
    <div className={'tiles ' + (compact ? 'compact' : full ? 'full' : '')}>
      {visible.map(([label, value, Icon, tone, caption]) => (
        <div key={label} className="card tile">
          <span className={'symbol ' + tone}>
            <Icon />
          </span>
          <div>
            <p>{label}</p>
            <strong>{value}</strong>
            {full && <small>{caption}</small>}
          </div>
        </div>
      ))}
    </div>
  )
}
