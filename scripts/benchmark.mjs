// Run from the repository root. Read the actual JDBC queries to keep the workload in sync.
import { readFileSync } from 'node:fs'
import { execFileSync } from 'node:child_process'

const project = process.argv[2]
if (!project || !/^[a-z0-9_-]+$/.test(project)) throw new Error('Supply the Compose project name')
const source = name => readFileSync('src/main/java/com/commutewatch/analytics/' + name + '.java', 'utf8')
const service = source('AnalyticsService')
const sql = name => service.split(name + ' = """')[1].split('"""')[0]
const route = sql('ARCHIVE') + sql('GROUPS')
const coverage = source('ArchiveController').split('"""')
function query(statement) {
  return execFileSync('docker', ['exec', '-i', project + '-postgres-1', 'sh', '-c',
    'psql -X -w -v ON_ERROR_STOP=1 -Atq -U "$POSTGRES_USER" -d "$POSTGRES_DB"'], {
    input: 'BEGIN READ ONLY;\n' + statement + ';\nROLLBACK;\n', encoding: 'utf8',
  }).trim()
}

const [first, last, stops] = query(
  'SELECT min(service_date),max(service_date),count(*) FROM commutewatch.archive_stops'
).split('|')
if (!stops || stops === '0') throw new Error('Import a train archive first')
console.log({ first, last, stops })
function measure(name, statement) {
  const explain = 'EXPLAIN (ANALYZE, BUFFERS, TIMING OFF, FORMAT JSON) ' + statement
  const run = () => JSON.parse(query(explain))[0]
  const { Plan } = run() // warm-up
  const scans = new Set()
  function visit(node) {
    if (node['Index Name'] || node['Relation Name'])
      scans.add(node['Node Type'] + ' ' + (node['Index Name'] ?? node['Relation Name']))
    for (const child of node.Plans ?? []) visit(child)
  }
  visit(Plan)
  const times = Array.from({ length: 5 }, () => run()['Execution Time']).sort((a,b) => a-b)
  console.log(name, times, 'median ms', times[2], [...scans])
}
measure('Stations', coverage[1])
measure('Daily coverage', coverage[3])
for (const [from, to, start] of [['ASD','UT', first], ['UT','ASD',first], ['ASD','UT',last]]) {
  const values = [from, to, start, last]
  if (!values.every(v => /^[A-Z0-9-]+$/.test(v))) throw new Error('Unexpected station or date')
  const statement = route.replace(/\?/g, () => "'" + values.shift() + "'")
  if (values.length) throw new Error('Review archive SQL bindings')
  console.log(query(statement).split('\n').find(row => row.startsWith('all|')))
  measure([from, to, start, last].join(' '), statement)
}
