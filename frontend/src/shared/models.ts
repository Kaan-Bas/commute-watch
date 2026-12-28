export type User = {
  id: string
  firstName: string
  lastName: string
  email: string
  role: string
  status: string
  createdAt: string
}
export type Page<T> = { items: T[]; page: number; totalPages: number; totalElements: number }
export type Station = { code: string; name: string }
export type Schedule = {
  enabled: boolean
  days: string[]
  preferredTime: string
  basis: 'ARRIVAL' | 'DEPARTURE'
  minutesBefore: number
  minutesAfter: number
}
export type Commute = {
  id: string
  name: string
  origin: Station
  destination: Station
  active: boolean
  schedule: Schedule
  delayThresholdMinutes: number
}
export type Preferences = Record<
  'delays' | 'weather' | 'disruptions' | 'cancellations' | 'email' | 'inApp',
  boolean
> & { delayThresholdMinutes: number }
type Numeric = number | null
export type Forecast = {
  state: string
  hourEnding: string | null
  retrievedAt: string | null
  temperatureC: Numeric
  precipitationMm: Numeric
  precipitationProbabilityPercent: Numeric
  windKmh: Numeric
  gustsKmh: Numeric
}
export type Status = {
  condition: string
  freshness: string
  latest: null | {
    assessment: {
      condition: string
      targetTime: string
      observedAt: string
      journey: null | {
        plannedDeparture: string
        plannedArrival: string
        estimatedDeparture: string | null
        estimatedArrival: string | null
        delayMinutes: Numeric
        cancelled: boolean | null
      }
      details: {
        weather: { origin: Forecast; destination: Forecast }
        warnings: { title: string; description: string; type: string; severity: string }[]
        recommendations: string[]
        limitations: string[]
      }
    }
  }
}
export type Alert = {
  id: string
  commuteId: string
  severity: string
  title: string
  description: string
  type: string
  lastObservedAt: string
}
export type Notice = {
  id: string
  commuteId: string
  alertId: string
  type: string
  severity: string
  transition: string
  title: string
  message: string
  createdAt: string
  readAt: string | null
  emailStatus: string
}
export type RailEvent = {
  id: string
  type: string
  title: string
  description: string | null
  active: boolean
  startTime: string | null
  expectedEndTime: string | null
  expectedDuration: string | null
  impact: Numeric
  additionalTravelTime: string | null
  sections: {
    stations: Station[]
    affectedStations: Station[]
    consequence: string | null
    severity: string | null
  }[]
  alternativeTransport: {
    description: string | null
    boardingPoints: { station: Station; description: string | null }[]
  }[]
  periods: { alternativeTransport: string | null }[]
  retrievedAt: string
}
export type Stop = {
  stationName: string | null
  stationCode: string | null
  plannedTime: string | null
  updatedTime: string | null
  delaySeconds: Numeric
  plannedPlatform: string | null
  updatedPlatform: string | null
}
export type Trip = {
  plannedDurationMinutes: Numeric
  updatedDurationMinutes: Numeric
  transfers: Numeric
  cancelled: boolean | null
  legs: {
    departure: Stop
    arrival: Stop
    trainType: string | null
    cancelled: boolean | null
    partiallyCancelled: boolean | null
  }[]
}
export type Point = {
  label: string
  journeys: number
  samples: number
  averageDelay: Numeric
  onTime: number
  late: number
  overFive: number
}
export type Report = {
  from: string
  to: string
  evidence: 'ESTIMATES' | 'ARCHIVE'
  latestObservation: string | null
  metrics: {
    journeys: number
    delaySamples: number
    averageDelay: Numeric
    maximumDelay: Numeric
    onTimePercent: Numeric
    cancellationSamples: number
    cancellations: number
    cancellationPercent: Numeric
    railSamples: number
    disruptions: number
    disruptionPercent: Numeric
    reliabilitySamples: number
    reliabilityPercent: Numeric
  }
  trends: { daily: Point[]; weekdays: Point[] }
  weather: Point[]
}
export type Assessment = NonNullable<Status['latest']>['assessment']
export type Preview = {
  source: 'MANUAL'
  assessment: Assessment
  connections: NonNullable<Assessment['journey']>[]
}
export type Coverage = {
  from: string | null
  to: string | null
  days: number
  stops: number
  stations: Station[]
}
