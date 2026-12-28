const timeZone = 'Europe/Amsterdam'
export const days = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']
export const pretty = (s: string) =>
  s.charAt(0).toUpperCase() + s.slice(1).toLowerCase().replaceAll('_', ' ')
export function date(
  t: string | Date | null,
  opts: Intl.DateTimeFormatOptions = {
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  },
) {
  return t ? new Intl.DateTimeFormat('en-GB', { ...opts, timeZone }).format(new Date(t)) : 'Unavailable'
}
export const time = (t: string | Date | null) => date(t, { hour: '2-digit', minute: '2-digit' })
export const localDay = (t = new Date()) => t.toLocaleDateString('sv-SE', { timeZone })
export function shift(day: string, n: number) {
  return new Date(Date.parse(day + 'T12:00Z') + n * 86400000).toISOString().slice(0, 10)
}
// Resolve both Dutch offsets. Choose the earlier overlap and shift through the spring gap like MonitoringPolicy.
export function instant(day: string, clock: string) {
  const early = new Date(day + 'T' + clock + '+02:00')
  return time(early) === clock ? early : new Date(day + 'T' + clock + '+01:00')
}
export const number = (value: number | null | undefined, unit = '') =>
  value == null ? '—' : Number(value.toFixed(1)) + unit
