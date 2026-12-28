import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import {
  Play,
  RotateCcw,
  TrainFront,
  ClockAlert,
  CloudRain,
  TriangleAlert,
  Unplug,
  CircleOff,
  CheckCircle2,
  Bell,
  FlaskConical,
} from 'lucide-react'
import { write } from '../shared/api'
import { Badge, Title, ErrorBox } from '../shared/ui'
import { AssessmentView } from '../commutes/Status'
import type { Assessment } from '../shared/models'

const scenarios = [
  ['NORMAL', 'Normal service', TrainFront],
  ['DELAY', 'Significant delay', ClockAlert],
  ['CANCELLATION', 'Train cancellation', CircleOff],
  ['DISRUPTION', 'Railway disruption', TriangleAlert],
  ['RAIN', 'Heavy precipitation', CloudRain],
  ['OUTAGE', 'Provider outage', Unplug],
  ['RESOLUTION', 'Disruption resolved', CheckCircle2],
] as const
type Key = (typeof scenarios)[number][0]
type Simulation = {
  source: 'SIMULATED'
  scenario: Key
  assessment: Assessment
  resolutions: string[]
  alerts: { title: string; severity: string; status: string }[]
  notifications: { transition: string; message: string }[]
}
export default function Simulator() {
  const [selected, set] = useState<Key>('DELAY')
  const run = useMutation({
    mutationFn: (scenario: Key) => write<Simulation>('/demo/scenarios/' + scenario, 'POST'),
  })
  const r = run.data
  return (
    <>
      <Title
        title="Scenario lab"
        subtitle="Explore how monitoring rules turn changing travel conditions into alerts."
        action={
          <span className="simulation">
            <FlaskConical />
            Simulation only
          </span>
        }
      />
      <section className="card stack">
        <div className="bar wrap">
          <h2>Choose a scenario</h2>
          <small>Fixed inputs · No live requests, emails or saved changes</small>
        </div>
        <div className="scenarios">
          {scenarios.map(([key, label, Icon]) => (
            <button
              type="button"
              className="btn"
              aria-pressed={key === selected}
              key={key}
              disabled={run.isPending}
              onClick={() => {
                set(key)
                run.reset()
              }}
            >
              <Icon />
              {label}
            </button>
          ))}
        </div>
        <div className="bar wrap">
          <p>Amsterdam Centraal → Utrecht Centraal · 08:00 departure · 5 min threshold</p>
          <div className="flex gap-2">
            <button
              className="btn"
              disabled={run.isPending}
              onClick={() => {
                run.reset()
                set('DELAY')
              }}
            >
              <RotateCcw />
              Reset
            </button>
            <button
              className="btn primary"
              disabled={run.isPending}
              onClick={() => run.mutate(selected)}
            >
              <Play />
              {run.isPending ? 'Running…' : 'Run scenario'}
            </button>
          </div>
        </div>
      </section>
      <ErrorBox error={run.error} />
      {!r && !run.error && (
        <section className="card stack">
          <h2>What happens during a run?</h2>
          <p>
            Controlled train and weather inputs pass through the monitoring engine. Inspect the
            assessment, alerts and in-app messages here. The resolution scenario first reports a signal
            failure and then clears it.
          </p>
        </section>
      )}
      {r && (
        <div className="columns even" aria-live="polite">
          <section className="card stack">
            <h2>Simulated journey</h2>
            <AssessmentView
              result={r.assessment}
              origin="Amsterdam Centraal"
              destination="Utrecht Centraal"
              label="Simulation clock"
            />
            {r.resolutions.map((text) => (
              <div className="tip advice" key={text}>
                {text}
              </div>
            ))}
            {!r.resolutions.length && !r.assessment.details.recommendations.length && (
              <small>No recommendation generated.</small>
            )}
          </section>
          <div className="stack">
            <section className="card stack">
              <h2 className="flex items-center gap-2">
                <TriangleAlert />
                Simulated alerts
              </h2>
              {!r.alerts.length ? (
                <p>No alerts generated.</p>
              ) : (
                r.alerts.map((a, i) => (
                  <div key={i} className="bar wrap">
                    <strong>{a.title}</strong>
                    <div>
                      <Badge value={a.severity} /> <Badge value={a.status} />
                    </div>
                  </div>
                ))
              )}
            </section>
            <section className="card stack">
              <h2 className="flex items-center gap-2">
                <Bell />
                Simulated inbox
              </h2>
              {!r.notifications.length ? (
                <p>No notifications generated.</p>
              ) : (
                r.notifications.map((n, i) => (
                  <div key={i}>
                    <Badge value={n.transition} />
                    <p className="mt-2">{n.message}</p>
                  </div>
                ))
              )}
            </section>
          </div>
        </div>
      )}
    </>
  )
}
