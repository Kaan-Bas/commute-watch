// The same railway panorama is cropped differently on wide and narrow panels.
export default function Scene({ banner = false }: { banner?: boolean }) {
  return (
    <svg
      className="scene"
      aria-hidden="true"
      viewBox={banner ? '0 55 760 478' : '0 0 760 640'}
      preserveAspectRatio={banner ? 'xMidYMid slice' : 'xMidYMax slice'}
    >
      <defs>
        <linearGradient id="sky" x2="0" y2="1">
          <stop stopColor="#92c8ff" />
          <stop offset="1" stopColor="#e2f5fc" />
        </linearGradient>
        <g id="tree">
          <path d="M0 0v-29" stroke="#154472" strokeWidth="4" />
          <path d="M0-12q-19-2-11-26q12-35 22 0q8 24-11 26" fill="#287982" />
          <path d="M0-12v-41q21 35 0 41" fill="#145e72" />
        </g>
        <g id="blade">
          <path d="M0 0V-101" stroke="#194367" strokeWidth="4" />
          <path d="M-17-97H0v69h-17z" fill="#265277" />
          {Array.from({ length: 8 }, (_, i) => (
            <path key={i} d={'M-15 ' + (-94 + i * 8) + 'h12'} stroke="#a9ccdb" strokeWidth="4" />
          ))}
        </g>
        <g id="house">
          <path fill="currentColor" d="M0 0v-60h6v-8h5v-6h10v6h6v8h6V0Z" />
          <path d="M4-57h25M4-5h25" stroke="#ffd398" strokeWidth="2" />
          {[0, 1, 2].map((n) => (
            <path
              key={n}
              d={'M6 ' + (-52 + n * 16) + 'h5v10H6zm9 0h4v10h-4zm8 0h5v10h-5z'}
              fill="#234e78"
            />
          ))}
        </g>
        <g id="cloud" fill="white">
          <path d="M0 0q7-15 24-12q8-30 36-26q21 2 28 24Q114-23 125 0z" />
        </g>
      </defs>
      <path fill="url(#sky)" d="M0 0h760v415H0z" />
      <circle cx="545" cy="214" r="79" fill="#ffdb83" />
      <g opacity=".87">
        <use href="#cloud" transform="translate(408 236) scale(1.16)" />
        <use href="#cloud" transform="translate(-60 204) scale(1.9)" />
        <use href="#cloud" transform="translate(216 259) scale(.8)" />
        <use href="#cloud" transform="translate(626 158) scale(1.6)" />
      </g>
      <g stroke="#24558b" strokeWidth="2.6" fill="none" strokeLinecap="round">
        <path d="M322 135q11 0 16 9q6-10 18-11m12 30q8-1 13 6q6-9 13-9m-104 16q9-2 14 5q4-8 12-8" />
      </g>
      <path
        fill="#9abed9"
        d="M0 351v-65l49-31 50 54 46-31 28 14h80v-26h16v-25h10v-14l7-57 7 57v14h9v25h13v30l42-14 40 30 55-57 26 18 42-19 38 29h202v82z"
      />
      <g>
        {Array.from({ length: 17 }, (_, i) => (
          <use
            key={i}
            href="#house"
            color={['#6297c1', '#e99a61', '#356797', '#f3be89', '#568cb0', '#4379a8'][i % 6]}
            transform={
              'translate(' + (i * 35 - 10) + ' 347) scale(1 ' + (0.88 + ((i * 7) % 5) * 0.11) + ')'
            }
          />
        ))}
      </g>
      <path fill="#538b8b" d="M0 337Q250 350 470 326T760 306v97H0z" />
      <g transform="translate(617 242)">
        <path fill="#965a48" d="M-18 5h36l18 90h-70Z" />
        <path fill="#d57e52" d="M-18 5H0l-4 90h-30z" />
        <path
          fill="#214566"
          d="M-25 8l6-15 18-13L20-6 26 8zm-20 50h88l-9 9h-72zM-8 78H6v17H-8zm-2-46h9v14h-9z"
        />
        <g transform="rotate(32)">
          <use href="#blade" />
          <use href="#blade" transform="rotate(90)" />
          <use href="#blade" transform="rotate(180)" />
          <use href="#blade" transform="rotate(270)" />
        </g>
        <circle r="7" fill="#f3bf80" />
      </g>
      {Array.from({ length: 20 }, (_, i) => (
        <use
          href="#tree"
          key={i}
          transform={
            'translate(' +
            (i * 43 - 18) +
            ' 361) scale(' +
            (i % 6 === 0 ? 1.7 : 0.6 + (i % 4) * 0.2) +
            ')'
          }
        />
      ))}
      <path d="M0 362h760v278H0z" fill="#74b9dd" />
      <path d="M0 472l760-57v99L0 610z" fill="#347baa" />
      {Array.from({ length: 62 }, (_, i) => (
        <rect
          key={i}
          x={(i * 137) % 760}
          y={480 + ((i * 47) % 160)}
          width={(i % 8) * 10 + 12}
          height={(i % 4) + 1}
          rx="2"
          fill={i % 2 ? '#b7e7ef' : '#3e94c6'}
        />
      ))}
      <path fill="#204670" d="M0 435l760-58v61L0 515z" />
      <path fill="#142f56" d="M0 478l760-62v12L0 499z" />
      {[58, 365, 635].map((x) => (
        <g key={x} transform={'translate(' + x + ' ' + (478 - x * 0.09) + ')'}>
          <path fill="#265780" d="M0 0h70l-13 25v70H14V25Z" />
          <path fill="#163a65" d="M0 0h29l8 25v70H14V25Z" />
          <path fill="#4a8fbc" d="M8 95h61l-9 7H-3z" />
        </g>
      ))}
      <path d="M0 455l760-61" stroke="#142f56" strokeWidth="12" />
      <g stroke="#254672" fill="none">
        <path
          d="M25 446V191h15v255M738 380V219h-8v161M40 195Q313 250 730 227M39 219L730 233M40 225l50-1-50-24"
          strokeWidth="3"
        />
        <path d="M331 267l-39-21 42-21h27" strokeWidth="5" />
      </g>
      <g transform="matrix(1 -.072 0 1 77 272)">
        <path d="M29 163h700" stroke="#152d52" strokeWidth="19" strokeDasharray="82 14" />
        <path d="M13 160Q-11 113 35 32Q53 3 98 7l622 42v108z" fill="#fcfdff" />
        <path d="M80 9l84-8 553 42v9z" fill="#90b2d8" />
        <path d="M134 22l586 40v53l-586-4Z" fill="#1541a0" />
        <path d="M131 131l589-4v12l-590 6z" fill="#1c70ed" />
        {[0, 1, 2, 3, 4, 5, 6, 7, 8].map((i) => (
          <g
            key={i}
            transform={
              'translate(' +
              (161 + i * 65) +
              ' ' +
              (34 + i * 4.05) +
              ') scale(1 ' +
              (1 - i * 0.045) +
              ')'
            }
          >
            {i === 0 || i === 4 || i === 6 ? (
              <>
                <rect width="43" height="117" y="-3" rx="4" fill="#2479f4" />
                <rect x="7" y="9" width="29" height="56" rx="5" fill="#122d60" />
                <path stroke="#133d93" strokeWidth="2" d="M21 0v114" />
              </>
            ) : (
              <>
                <rect width="54" height="61" rx="6" fill="#0b2752" />
                <path d="M4 5h43L6 46z" fill="#214775" />
              </>
            )}
          </g>
        ))}
        <path fill="#aac7e5" d="M382 28l10 1v129h-10zM528 37h7v121h-7z" />
        <path
          fill="#1769ee"
          d="M10 158Q-9 124 17 70L34 34Q45 9 81 7L114 9Q145 11 143 44L131 134Q128 161 104 163Z"
        />
        <path
          fill="#102c58"
          d="M12 109Q10 96 24 65l15-30q7-14 32-14l43 3q21 1 17 22l-12 55q-3 14-21 14H29q-14 0-17-6"
        />
        <path fill="#2c5385" d="M24 88l21-48q5-10 17-10l45 2-51 56Z" />
        <path d="M27 100l30-13m48 14-19-13" stroke="#749ec6" strokeWidth="3" />
        <path d="M18 127l16 4m52 1 20-5" stroke="white" strokeWidth="7" strokeLinecap="round" />
        <path d="M13 146h91l-7 15H20z" fill="#193c76" />
        <rect x="44" y="146" width="25" height="20" rx="4" fill="#122949" />
      </g>
      <path d="M0 589Q154 511 364 640H0M760 510Q601 531 492 640h268" fill="#277975" />
      <path d="M0 609Q130 552 275 640H0M760 550Q613 568 558 640h202" fill="#125264" />
      {Array.from({ length: 43 }, (_, i) => {
        const x = i % 2 ? (i * 59) % 167 : 760 - ((i * 49) % 125)
        return (
          <g
            key={i}
            transform={
              'translate(' +
              x +
              ' ' +
              (595 + ((i * 33) % 55) - (x > 500 ? 28 : 0)) +
              ') rotate(' +
              (((i * 29) % 45) - 22) +
              ')'
            }
          >
            <path d="M0 39V0" stroke="#83ba87" strokeWidth="3" />
            <path
              d="M0 0q-10 0-9-19l6 5 4-7 3 6 6-4Q10 0 0 0"
              fill={['#ffb84a', '#ff7352', '#ff9677'][i % 3]}
            />
          </g>
        )
      })}
    </svg>
  )
}
