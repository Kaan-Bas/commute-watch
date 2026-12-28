import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { ArrowRightLeft, MapPin } from 'lucide-react'
import type { Station } from '../shared/models'
import { resource } from '../shared/api'
import { ErrorBox } from '../shared/ui'
export type PairValue = [Station | null, Station | null]
function Search({
  label,
  station,
  catalogue,
  change,
}: {
  label: string
  station: Station | null
  catalogue?: Station[]
  change: (s: Station | null) => void
}) {
  const [text, setText] = useState(station?.name ?? '')
  const [term, setTerm] = useState('')
  const [open, setOpen] = useState(false)
  useEffect(() => {
    const timer = setTimeout(() => setTerm(text.trim()), 300)
    return () => clearTimeout(timer)
  }, [text])
  const q = useQuery({
    ...resource<Station[]>('/stations?query=' + encodeURIComponent(term)),
    enabled: !catalogue && open && term.length >= 2,
    staleTime: 600000,
  })
  const matches = catalogue
    ? catalogue
        .filter((s) => [s.code, s.name].some((v) => v.toLowerCase().includes(term.toLowerCase())))
        .slice(0, 30)
    : q.data
  return (
    <div
      className="search"
      onBlur={(e) => {
        if (!e.currentTarget.contains(e.relatedTarget)) setOpen(false)
      }}
      onKeyDown={(e) => {
        if (e.key === 'Escape') setOpen(false)
      }}
    >
      <label>
        {label}
        <div className="relative">
          <MapPin />
          <input
            type="search"
            autoComplete="off"
            placeholder="Search stations"
            maxLength={100}
            required
            value={text}
            onFocus={() => setOpen(true)}
            onChange={(e) => {
              setText(e.target.value)
              change(null)
              setOpen(true)
            }}
          />
        </div>
      </label>
      {open && text.trim().length >= (catalogue ? 1 : 2) && (
        <div className="results">
          {term !== text.trim() || (!catalogue && q.isPending) ? (
            <p>Searching…</p>
          ) : !catalogue && q.error ? (
            <ErrorBox error={q.error} />
          ) : matches?.length ? (
            matches.map((s) => (
              <button
                type="button"
                key={s.code}
                onMouseDown={(e) => e.preventDefault()}
                onClick={() => {
                  setText(s.name)
                  change(s)
                  setOpen(false)
                }}
              >
                {s.name} <small>{s.code}</small>
              </button>
            ))
          ) : (
            <p>No stations found</p>
          )}
        </div>
      )}
    </div>
  )
}
export function Stations({
  pair,
  set,
  catalogue,
}: {
  catalogue?: Station[]
  pair: PairValue
  set: (p: PairValue) => void
}) {
  const [swap, setSwap] = useState(0)
  return (
    <div className="stations">
      <Search
        catalogue={catalogue}
        key={swap + 'a'}
        label="From"
        station={pair[0]}
        change={(s) => set([s, pair[1]])}
      />
      <button
        className="icon swap"
        type="button"
        aria-label="Swap stations"
        onClick={() => {
          set([pair[1], pair[0]])
          setSwap(swap + 1)
        }}
      >
        <ArrowRightLeft />
      </button>
      <Search
        catalogue={catalogue}
        key={swap + 'b'}
        label="To"
        station={pair[1]}
        change={(s) => set([pair[0], s])}
      />
    </div>
  )
}
export function pairError(pair: PairValue) {
  return !pair[0] || !pair[1]
    ? 'Select both stations from the search results.'
    : pair[0].code === pair[1].code
      ? 'Choose two different stations.'
      : ''
}
