import { lazy, Suspense, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { saveDocument } from './documents.js'
import { post } from './services/api.js'
import { dateText, Field, formValues, Heading, inr, LoadState, RecordPicker, Select, today, useRecords, useSave } from './Records.jsx'

const Chart = lazy(() => import('./TrendChart.jsx'))

const reportTypes = [
  'DAILY_COLLECTION', 'MONTHLY_COLLECTION', 'BILLED_RENT', 'OUTSTANDING', 'ACCOUNT_STATEMENT', 'ADVANCES',
  'DEPOSITS', 'EXPENSES', 'OPERATING_RESULT', 'CASH_FLOW', 'MACHINE_RESULT', 'INVENTORY', 'MAINTENANCE', 'PART_USAGE', 'CUSTOMER_AREAS'
]

export function Reports() {
  const { t } = useTranslation()
  const [query] = useSearchParams()
  const [kind, setKind] = useState(reportTypes.includes(query.get('kind')) ? query.get('kind') : 'DAILY_COLLECTION')
  const [filters, setFilters] = useState({ from: today().slice(0, 7) + '-01', to: today(), customerId: query.get('customer') || '', machineId: query.get('machine') || '' })
  const [selected, select] = useState(kind)
  const queryString = new URLSearchParams(Object.entries(filters).filter(([, value]) => value !== ''))
  const resource = useRecords(`/reports/${selected}?${queryString}`)
  const exporting = useSave()
  const dated = !['OUTSTANDING', 'ADVANCES', 'MACHINE_RESULT', 'INVENTORY', 'CUSTOMER_AREAS'].includes(kind)
  const pickCustomer = ['DAILY_COLLECTION', 'MONTHLY_COLLECTION', 'BILLED_RENT', 'OUTSTANDING', 'ACCOUNT_STATEMENT', 'ADVANCES', 'DEPOSITS', 'MAINTENANCE'].includes(kind)
  const pickMachine = ['BILLED_RENT', 'OUTSTANDING', 'DEPOSITS', 'EXPENSES', 'MACHINE_RESULT', 'INVENTORY', 'MAINTENANCE'].includes(kind)
  const pickArea = ['DAILY_COLLECTION', 'MONTHLY_COLLECTION', 'BILLED_RENT', 'OUTSTANDING', 'ADVANCES', 'CUSTOMER_AREAS'].includes(kind)
  return <>
    <Heading title={t('reports')} />
    <form className="workspace-form inline-filter" onSubmit={(event) => {
      const values = formValues(event)
      delete values.kind
      setFilters(values)
      select(kind)
    }}>
      <label>{t('report')}<select name="kind" value={kind} onChange={(event) => setKind(event.target.value)}>
        {reportTypes.map((type) => <option key={type} value={type}>{t(type === 'MAINTENANCE' ? 'MAINTENANCE_REPORT' : type)}</option>)}
      </select></label>
      {dated && <><Field name="from" type="date" value={filters.from || today().slice(0, 7) + '-01'} max={today()} />
        <Field name="to" type="date" value={filters.to || today()} max={today()} /></>}
      {pickArea && <Field name="area" maxLength={100} />}
      {pickCustomer && <RecordPicker kind="customers" name="customerId" label="customer" fixed={query.get('customer')} optional />}
      {pickMachine && <RecordPicker kind="machines" name="machineId" label="machine" fixed={query.get('machine')} optional />}
      {['DAILY_COLLECTION', 'MONTHLY_COLLECTION'].includes(kind) && <Select name="method" options={['CASH', 'UPI', 'BANK', 'OTHER']} />}
      {['BILLED_RENT', 'OUTSTANDING'].includes(kind) && <Select name="status" options={['UNPAID', 'PARTIALLY_PAID', 'PAID']} />}
      {kind === 'INVENTORY' && <Select name="status" options={['AVAILABLE', 'RENTED', 'MAINTENANCE', 'DAMAGED', 'RETIRED']} />}
      {kind === 'MAINTENANCE' && <Select name="status" options={['PENDING', 'SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED']} />}
      {kind === 'EXPENSES' && <Select name="category" options={['MACHINE_PURCHASE', 'FILTERS', 'PARTS', 'REPAIR', 'INSTALLATION', 'TRANSPORT', 'FUEL', 'EQUIPMENT', 'MARKETING', 'OTHER']} />}
      <button className="primary">{t('runReport')}</button>
    </form>
    <LoadState resource={resource} />
    {resource.data && <section>
      <div className="button-row">{['CSV', 'XLSX', 'PDF'].map((format) => <button key={format} className="secondary"
        disabled={exporting.busy} onClick={() => exporting.run(() => saveDocument(`/reports/${selected}/export?${queryString}&format=${format}`,
          `${selected.toLowerCase()}.${format.toLowerCase()}`), format)}>{t('download')} {format}</button>)}</div>
      {exporting.error && <p className="error" role="alert">{t(exporting.error, { defaultValue: t('operationError') })}</p>}
      {resource.data.rows.length === 0 ? <p className="panel">{t('noReportRows')}</p> : <div className="panel report-table">
        <table>
          <thead><tr>{resource.data.columns.map((column) => <th key={column}>{t(column, { defaultValue: column.replaceAll('_', ' ') })}</th>)}</tr></thead>
          <tbody>{resource.data.rows.map((row, index) => <tr key={index}>{resource.data.columns.map((column) =>
            <td key={column}>{formatValue(row[column], t)}</td>)}</tr>)}</tbody>
        </table>
      </div>}
    </section>}
  </>
}

function formatValue(value, t) {
  if (value == null) return '—'
  if (typeof value === 'boolean') return t(value ? 'capital' : 'operating')
  if (typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value)) return dateText(value)
  if (typeof value === 'string' && /^[A-Z_]+$/.test(value)) return t(value, { defaultValue: value })
  return value
}

export function Notifications({ compact = false }) {
  const { t } = useTranslation()
  const [unread, setUnread] = useState(compact)
  const [revision, revise] = useState(0)
  const resource = useRecords(`/notifications?unread=${unread}`, revision)
  const saving = useSave(() => revise((value) => value + 1))
  return <section className={compact ? 'record-section' : undefined}>
    <Heading title={t(compact ? 'todaysTasks' : 'notifications')} to={compact ? '/notifications' : undefined} action={t('open')} />
    {!compact && <label className="action-button"><input type="checkbox" checked={unread}
      onChange={(event) => setUnread(event.target.checked)} />{t('unread')}</label>}
    <LoadState resource={resource} empty={!resource.data?.length} />
    {saving.error && <p className="error" role="alert">{t('operationError')}</p>}
    <ul className="customer-list">{resource.data?.slice(0, compact ? 5 : 100).map((entry) => <li className="panel customer-row" key={entry.key}>
      <div><strong>{t(entry.kind)}</strong><p>{entry.subject} · {dateText(entry.due)}</p></div>
      <div className="button-row">
        <Link className="secondary action-button" to={entry.link}>{t('open')}</Link>
        {!compact && !entry.read && <button className="secondary" disabled={saving.busy}
          onClick={() => saving.run(() => post('/notifications/read', { key: entry.key }), entry.key)}>{t('markRead')}</button>}
        {!compact && entry.read && <span>{t('read')}</span>}
      </div>
    </li>)}</ul>
  </section>
}

const moneyMetrics = {
  billedThisMonth: '/bills', collectedForThisMonth: '/bills', outstanding: '/reports?kind=OUTSTANDING',
  cashThisMonth: '/payments', operatingExpenses: '/expenses', estimatedCashResult: '/reports?kind=OPERATING_RESULT'
}

export function DashboardPanels({ summary }) {
  const { t } = useTranslation()
  const [months, setMonths] = useState('6')
  const charts = useRecords(`/dashboard/charts?months=${months}`)
  const activity = useRecords('/dashboard/activity')
  const paths = { customer: 'customers', rental: 'rentals', service: 'services', bill: 'bills', payment: 'payments' }
  return <>
    {summary?.lifetimeProfit != null && <section className="panel record-section" aria-labelledby="lifetime-profit">
      <h2 id="lifetime-profit">{t('lifetimeProfit')}</h2>
      <strong className="text-2xl">{inr(summary.lifetimeProfit)}</strong>
      <p>{t('lifetimePayments')}: {inr(summary.lifetimeCollected)} · {t('lifetimeCosts')}: {inr(summary.lifetimeCosts)}</p>
    </section>}
    {summary && <section className="stat-grid record-section">
      {Object.entries(moneyMetrics).filter(([key]) => summary[key] != null).map(([key, path]) => <Link to={path} className="stat-card amount-card" key={key}>
        <span>{t(key)}</span><strong>{inr(summary[key])}</strong>
      </Link>)}
      {[['pendingServices', '/services'], ['pendingComplaints', '/complaints']].filter(([key]) => summary[key] != null).map(([key, path]) =>
        <Link to={path} className="stat-card amount-card" key={key}><span>{t(key)}</span><strong>{summary[key]}</strong></Link>)}
    </section>}
    <Notifications compact />
    <section className="record-section workspace-form">
      <label>{t('months')}<select value={months} onChange={(event) => setMonths(event.target.value)}>
        {['3', '6', '12', '24'].map((choice) => <option key={choice}>{choice}</option>)}
      </select></label>
    </section>
    <LoadState resource={charts} />
    {charts.data && <div className="charts-grid">
      <Suspense fallback={<p>{t('loading')}</p>}>
        <Chart title="billedCollected" data={charts.data.trend} series={['billed', 'collected']} monetary />
        <Chart title="cashCosts" data={charts.data.trend} series={['cash', 'costs']} monetary />
        <Chart title="customerGrowth" data={charts.data.trend} series={['customers']} line />
      </Suspense>
      <Breakdown title="availability" rows={charts.data.stock} />
      <Breakdown title="aging" rows={charts.data.aging} monetary />
      {summary && <section className="panel"><h2>{t('progress')}</h2>
        <progress aria-label={t('progress')} value={summary.collectedForThisMonth || 0} max={summary.billedThisMonth || 1} />
        <p>{inr(summary.collectedForThisMonth)} / {inr(summary.billedThisMonth)}</p></section>}
    </div>}
    {activity.data?.length > 0 && <section className="record-section">
      <h2>{t('recentActivity')}</h2>
      <ul className="customer-list">{activity.data.map((item, index) => <li className="panel customer-row" key={index}>
        <div><strong>{t(item.eventType)}</strong><p>{dateText(item.createdAt)}</p></div>
        <Link className="secondary action-button" to={`/${paths[item.recordType]}/${item.recordId}`}>{t('open')}</Link>
      </li>)}</ul>
    </section>}
  </>
}

function Breakdown({ title, rows = [], monetary }) {
  const { t } = useTranslation()
  return <section className="panel">
    <h2>{t(title)}</h2>
    {rows.length ? <ul className="customer-list">{rows.map((row) => <li className="customer-row" key={row.name}>
      <span>{t(row.name)}</span><strong>{monetary ? inr(row.value) : row.value}</strong>
    </li>)}</ul> : <p>{t('noRecords')}</p>}
  </section>
}
