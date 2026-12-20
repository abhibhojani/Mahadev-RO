import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { post, put } from './services/api.js'
import { dateText, Field, formValues, Heading, inr, LoadState, SaveButton, Select, useRecords, useSave } from './Records.jsx'
import { Attachments } from './Communication.jsx'

const machineStatuses = ['AVAILABLE', 'MAINTENANCE', 'DAMAGED', 'RETIRED']

export function Inventory() {
  const { t } = useTranslation()
  const [filter, setFilter] = useState({ search: '', status: '', page: 0 })
  const machines = useRecords(`/machines?${new URLSearchParams(filter)}`)
  const summary = useRecords('/dashboard/summary')
  return <>
    <Heading title={t('machines')} to="/machines/new" action={t('addMachine')} />
    <section className="panel record-section" aria-labelledby="inventory-total">
      <h2 id="inventory-total">{t('totalMachines')}</h2>
      <LoadState resource={summary} />
      {summary.data?.totalMachines != null && <strong className="text-2xl">{summary.data.totalMachines}</strong>}
    </section>
    <form className="workspace-form inline-filter" onSubmit={(event) => setFilter({ ...formValues(event), page: 0 })}>
      <Field name="search" type="search" maxLength={120} />
      <Select name="status" options={[...machineStatuses, 'RENTED']} />
      <button className="secondary">{t('search')}</button>
    </form>
    <LoadState resource={machines} empty={!machines.data?.length} />
    <ul className="customer-list">
      {machines.data?.map((machine) => <li className="panel customer-row" key={machine.id}>
        <div><strong>{machine.brand} {machine.model}</strong><p>{machine.code} · {t(machine.status)}</p></div>
        <Link className="secondary action-button" to={`/machines/${machine.id}`}>{t('open')}</Link>
      </li>)}
    </ul>
    {(filter.page > 0 || machines.data?.length === 50) && <div className="pagination">
      <button className="secondary" disabled={filter.page === 0} onClick={() => setFilter({ ...filter, page: filter.page - 1 })}>{t('previous')}</button>
      <button className="secondary" disabled={machines.data?.length !== 50} onClick={() => setFilter({ ...filter, page: filter.page + 1 })}>{t('next')}</button>
    </div>}
  </>
}

function MachineFields({ machine }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const saving = useSave((result) => navigate(`/machines/${result.id}`, { replace: true }))

  function submit(event) {
    const values = formValues(event)
    values.purchaseDate ||= null
    values.purchasePrice ||= '0'
    values.serviceIntervalDays ||= null
    values.status ||= machine?.status || 'AVAILABLE'
    saving.run(() => machine ? put(`/machines/${machine.id}`, values) : post('/machines', values), JSON.stringify(values))
  }

  return <>
    <Heading title={t(machine ? 'editMachine' : 'addMachine')} />
    <form className="panel workspace-form" onSubmit={submit}>
      <Field name="brand" value={machine?.brand} required maxLength={100} />
      <Field name="model" value={machine?.model} required maxLength={100} />
      <Field name="serialNumber" value={machine?.serialNumber} maxLength={100} />
      <Field name="purchaseDate" value={machine?.purchaseDate} type="date" />
      <Field name="purchasePrice" value={machine?.purchasePrice} type="number" min="0" max="9999999999.99" step="0.01" />
      <Field name="condition" value={machine?.condition} maxLength={120} />
      <Field name="serviceIntervalDays" value={machine?.serviceIntervalDays} type="number" min="1" max="3650" />
      {machine?.status === 'RENTED' ? <p>{t('RENTED')}</p>
        : <Select name="status" value={machine?.status ?? 'AVAILABLE'} options={machineStatuses} required />}
      <label>{t('notes')}<textarea name="notes" defaultValue={machine?.notes} rows={3} maxLength={1000} /></label>
      <SaveButton saving={saving} />
    </form>
  </>
}

export function MachineForm() {
  const { id } = useParams()
  const resource = useRecords(id ? `/machines/${id}` : null)
  if (id && !resource.data) return <LoadState resource={resource} />
  return <MachineFields key={id} machine={resource.data} />
}

export function MachineDetail() {
  const { t } = useTranslation()
  const { id } = useParams()
  const resource = useRecords(`/machines/${id}`)
  const machine = resource.data
  if (!machine) return <LoadState resource={resource} />
  return <>
    <Heading title={`${machine.code} · ${machine.brand} ${machine.model}`} to={`/machines/${id}/edit`} action={t('edit')} />
    <div className="button-row">
      <Link className="secondary action-button" to="/machines">{t('back')}</Link>
      {machine.status === 'AVAILABLE' && <Link to={`/rentals/new?machine=${id}`} className="secondary action-button">{t('assignMachine')}</Link>}
      <Link className="secondary action-button" to={`/services?machine=${id}`}>{t('services')}</Link>
      <Link className="secondary action-button" to={`/expenses?machine=${id}`}>{t('expenses')}</Link>
      <Link className="secondary action-button" to={`/reports?kind=MACHINE_RESULT&machine=${id}`}>{t('MACHINE_RESULT')}</Link>
      <Link className="secondary action-button" to={`/machines/${id}/qr`}>{t('qrLabel')}</Link>
    </div>
    <dl className="panel record-facts">
      {[
        ['status', t(machine.status)], ['serialNumber', machine.serialNumber], ['purchaseDate', dateText(machine.purchaseDate)],
        ['purchasePrice', inr(machine.purchasePrice)], ['condition', machine.condition],
        ['serviceIntervalDays', machine.serviceIntervalDays], ['notes', machine.notes]
      ].map(([key, value]) => <div key={key}><dt>{t(key)}</dt><dd>{value || '—'}</dd></div>)}
    </dl>
    <RentalHistory machineId={id} />
    <Attachments type="MACHINE" id={id} />
  </>
}

export function MachineLabel() {
  const { t } = useTranslation()
  const { id } = useParams()
  const record = useRecords(`/machines/${id}`)
  if (!record.data) return <LoadState resource={record} />
  const apiRoot = import.meta.env.VITE_API_BASE_URL || '/api/v1'
  const source = `${apiRoot}/machines/${id}/qr?${new URLSearchParams({ origin: window.location.origin })}`
  return <>
    <Heading title={t('qrLabel')} />
    <div className="button-row no-print">
      <Link className="secondary action-button" to={`/machines/${id}`}>{t('back')}</Link>
      <button className="secondary" onClick={() => window.print()}>{t('printLabel')}</button>
    </div>
    <section className="panel print-document">
      <img src={source} width="218" height="218" alt={t('qrLabel')} />
      <strong>{record.data.code}</strong><p>{record.data.brand} {record.data.model}</p>
    </section>
  </>
}

export function RentalHistory({ customerId, machineId }) {
  const { t } = useTranslation()
  const params = new URLSearchParams(customerId ? { customerId } : { machineId })
  const resource = useRecords(`/rentals?${params}`)
  return <section className="record-section">
    <h2>{t('rentals')}</h2>
    <LoadState resource={resource} empty={!resource.data?.length} />
    <ul className="customer-list">{resource.data?.map((rental) => <li className="panel customer-row" key={rental.id}>
      <div><strong>{rental.code} · {customerId ? rental.machineCode : rental.customerName}</strong>
        <p>{dateText(rental.installationDate)} · {t(rental.status)}</p></div>
      <Link className="secondary action-button" to={`/rentals/${rental.id}`}>{t('open')}</Link>
    </li>)}</ul>
  </section>
}
