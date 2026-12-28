// Local portfolio launcher. All paths are relative to the repository, including Docker bind mounts.
import { randomBytes } from 'node:crypto'
import { spawnSync } from 'node:child_process'
import { existsSync, mkdirSync, writeFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

process.chdir(fileURLToPath(new URL('../', import.meta.url)))
mkdirSync('.artifacts', { recursive: true })
const generated = '.artifacts/demo.env'
const config = ['compose', '-p', 'commutewatch-demo', '-f', 'compose.yaml', '-f', 'compose.demo.yaml',
  '--profile', 'app']

// A clean checkout can run the archive and simulator without a subscription or a shared password.
if (!existsSync('.env') && !existsSync(generated)) {
  writeFileSync(generated, [
    'POSTGRES_DB=commutewatch',
    'POSTGRES_USER=commutewatch',
    'POSTGRES_PASSWORD=' + randomBytes(32).toString('hex'),
    '',
  ].join('\n'), { flag: 'wx', mode: 0o600 })
}
if (existsSync('.env')) config.push('--env-file', '.env')
if (existsSync(generated)) config.push('--env-file', generated)

function compose(...args) {
  const result = spawnSync('docker', [...config, ...args], { stdio: 'inherit', windowsHide: true })
  if (result.status !== 0) {
    console.error('Docker Compose failed. Check Docker and the configuration in docs/demo-guide.md.')
    process.exit(result.status ?? 1)
  }
}

if (process.argv[2] === 'stop') {
  compose('stop')
  process.exit(0)
}

const filename = 'services-2026-11.csv.gz'
const file = resolve('.artifacts', filename)
async function download() {
  const response = await fetch('https://opendata.rijdendetreinen.nl/public/services/' + filename,
    { signal: AbortSignal.timeout(90000) })
  if (!response.ok) throw new Error('HTTP ' + response.status)
  const chunks = []
  let size = 0
  for await (const chunk of response.body) {
    size += chunk.length
    if (size > 40000000) throw new Error('Download exceeds sample size limit')
    chunks.push(chunk)
  }
  const bytes = Buffer.concat(chunks)
  if (bytes[0] !== 31 || bytes[1] !== 139) throw new Error('Expected gzip data')
  writeFileSync(file, bytes, { flag: 'wx' })
}

compose('up', '--build', '-d', '--wait')
if (!existsSync(file)) {
  console.log('Downloading the November 2026 train archive from Rijden de Treinen (CC BY 4.0, 33.1 MiB).')
  try {
    await download()
  } catch {
    console.error('Archive unavailable. The simulator still works. See docs/demo-guide.md for manual import.')
    process.exitCode = 1
  }
}
if (existsSync(file)) {
  compose('run', '--rm', '--no-deps', '-e', 'JAVA_TOOL_OPTIONS=-Xmx384m',
    '-v', file + ':/data/' + filename + ':ro', 'backend', '--server.address=127.0.0.1',
    '--server.port=0', '--archive.file=/data/' + filename,
    '--archive.from=2026-11-02', '--archive.to=2026-11-08')
}
console.log('Open http://localhost:5174 and register a demo account.')
