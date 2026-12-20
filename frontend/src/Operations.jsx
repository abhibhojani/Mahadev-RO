import { useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { post, put } from './services/api.js'
import { useOfflineAction } from './AppRuntime.jsx'
import { Attachments, MessageComposer } from './Communication.jsx'
import { dateText, Field, formValues, Heading, inr, LoadState, RecordPicker, SaveButton, Select, today, useRecords, useSave } from './Records.jsx'

const serviceCategories = ['GENERAL', 'SEDIMENT', 'CARBON', 'MEMBRANE', 'PUMP', 'LEAK', 'INSTALLATION', 'UNINSTALLATION', 'OTHER']
const complaintCategories = ['LEAK', 'LOW_FLOW', 'NOISE', 'QUALITY', 'NOT_WORKING', 'OTHER']
const priorities = ['LOW', 'NORMAL', 'HIGH', 'URGENT']
const partCategories = ['SEDIMENT', 'CARBON', 'MEMBRANE', 'PUMP', 'PIPE', 'CONNECTOR', 'ELECTRICAL', 'OTHER']
const expenseCategories = ['MACHINE_PURCHASE', 'FILTERS', 'PARTS', 'REPAIR', 'INSTALLATION', 'TRANSPORT', 'FUEL', 'EQUIPMENT', 'MARKETING', 'OTHER']
const money = { type: 'number', min: '0', max: '9999999999.99', step: '0.01' }
const configs = {
  services: { title: 'scheduleService', statuses: ['PENDING', 'SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'] },
  complaints: { title: 'addComplaint', statuses: ['PENDING', 'IN_PROGRESS', 'RESOLVED'] },
  parts: { title: 'addPart' },
  expenses: { title: 'addExpense' }
}

export function OperationList({ kind }) {
  const { t } = useTranslation()
  const [params] = useSearchParams()
  const [filters, setFilters] = useState({ customerId: params.get('customer') || '', machineId: params.get('machine') || '', page: 0 })
  const config = configs[kind]
  const resource = useRecords(`/${kind}?${new URLSearchParams(Object.entries(filters).filter(([, value]) => value !== ''))}`)
  return <>
    <Heading title={t(kind)} to={`/${kind}/new${params.size ? '?' + params : ''}`} action={t(config.title)} />
    <form className="workspace-form inline-filter" onSubmit={(event) => {
      const values = formValues(event)
      setFilters({ ...filters, ...values, page: 0, overdue: values.overdue === 'on', lowStock: values.lowStock === 'on' })
    }}>
      {config.statuses && <Select name="status" options={config.statuses} />}
      {kind === 'services' && <label className="action-button"><input name="overdue" type="checkbox" />{t('overdue')}</label>}
      {kind === 'parts' && <><Field name="search" type="search" maxLength={120} />
        <label className="action-button"><input name="lowStock" type="checkbox" />{t('lowStock')}</label></>}
      {kind === 'expenses' && <><Field name="search" type="search" maxLength={120} /><Field name="from" type="date" />
        <Field name="to" type="date" /><Select name="category" options={expenseCategories} /></>}
      <button className="secondary">{t('search')}</button>
    </form>
    <LoadState resource={resource} empty={!resource.data?.length} />
    <ul className="customer-list">{resource.data?.map((record) => <li className="panel customer-row" key={record.id}>
      <div><strong>{record.customerName || record.name || record.description}</strong>
        <p>{t(record.category)} · {record.status ? t(record.status) : record.unit ? `${record.quantity} ${record.unit}` : inr(record.amount)}</p>
        <p>{record.machineCode || record.code} {dateText(record.scheduledOn || record.reportedOn || record.occurredOn)}</p>
      </div><Link className="secondary action-button" to={`/${kind}/${record.id}`}>{t('open')}</Link>
    </li>)}</ul>
    {(filters.page > 0 || resource.data?.length === 50) && <div className="pagination">
      <button className="secondary" disabled={filters.page === 0} onClick={() => setFilters({ ...filters, page: filters.page - 1 })}>{t('previous')}</button>
      <button className="secondary" disabled={resource.data?.length !== 50} onClick={() => setFilters({ ...filters, page: filters.page + 1 })}>{t('next')}</button>
    </div>}
  </>
}

export function NewOperation({ kind }) {
  const { id } = useParams()
  const record = useRecords(id ? `/${kind}/${id}` : null)
  if (id && !record.data) return <LoadState resource={record} />
  return <OperationForm key={`${kind}/${id}`} kind={kind} record={record.data} />
}

function OperationForm({ kind, record }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const saving = useSave((result) => navigate(`/${kind}/${result.service?.id || result.id}`, { replace: true }))
  const service = kind === 'services'
  const complaint = kind === 'complaints'
  const part = kind === 'parts'
  return <>
    <Heading title={t(record ? kind === 'expenses' ? 'correct' : 'edit' : configs[kind].title)} />
    <form className="panel workspace-form" onSubmit={(event) => {
      const values = formValues(event)
      for (const key of ['machineId', 'serviceId', 'customerId', 'unitCost']) {
        if (values[key] === '') values[key] = null
      }
      saving.run((key) => record ? put(`/${kind}/${record.id}`, values) : post(`/${kind}`, values, key), JSON.stringify(values))
    }}>
      {(service || complaint) && <>
        <RecordPicker kind="customers" name="customerId" label="customer" fixed={params.get('customer')} />
        <RecordPicker kind="machines" name="machineId" label="machine" fixed={params.get('machine')} />
        <Select name="category" options={service ? serviceCategories : complaintCategories} required />
        <Field name="date" type="date" value={today()} max={complaint ? today() : undefined} required />
        {service ? <label>{t('notes')}<textarea rows={4} name="notes" maxLength={1000} /></label>
          : <><Select name="priority" options={priorities} value="NORMAL" required />
            <label>{t('description')}<textarea name="description" rows={4} maxLength={1000} required /></label></>}
      </>}
      {part && <>
        <Field name="name" value={record?.name} maxLength={120} required />
        <Select name="category" options={partCategories} value={record?.category} required />
        <Field name="unit" value={record?.unit} maxLength={24} required />
        <Field name="unitCost" value={record?.unitCost} {...money} />
        <Field name="minimumQuantity" value={record?.minimumQuantity ?? '0'} type="number" min="0" max="1000000" required />
        <Field name="supplier" value={record?.supplier} maxLength={160} />
      </>}
      {kind === 'expenses' && <>
        <Select name="category" options={expenseCategories} value={record?.category} required />
        <Field name="amount" value={record?.amount} {...money} min="0.01" required />
        <Field name="date" value={record?.occurredOn || today()} type="date" max={today()} required />
        <Field name="description" value={record?.description} maxLength={500} required />
        <RecordPicker kind="machines" name="machineId" label="machine" fixed={params.get('machine') || record?.machineId} optional />
        {!record && <Field name="serviceId" label="services" type="number" min="1" value={params.get('service')} />}
        <Field name="supplier" value={record?.supplier} maxLength={160} />
        {record && <Field name="correctionReason" maxLength={500} required />}
      </>}
      <SaveButton saving={saving} />
    </form>
  </>
}

export function OperationDetail({ kind }) {
  const { t } = useTranslation()
  const { id } = useParams()
  const [revision, revise] = useState(0)
  const [mode, setMode] = useState('')
  const resource = useRecords(`/${kind}/${id}`, revision)
  const customer = useRecords(kind === 'services' && resource.data ? `/customers/${resource.data.service.customerId}` : null)
  const movements = useRecords(kind === 'parts' ? `/parts/${id}/movements` : null, revision)
  const saving = useSave(() => { revise((value) => value + 1); setMode('') })
  if (!resource.data) return <LoadState resource={resource} />
  const record = kind === 'services' ? resource.data.service : resource.data
  const closedService = ['CANCELLED', 'COMPLETED'].includes(record.status)
  const actions = kind === 'services' && !closedService ? ['complete', 'reschedule', 'changeStatus']
    : kind === 'complaints' && record.status !== 'RESOLVED' ? ['changeStatus', ...(!record.serviceId ? ['linkService'] : [])]
      : kind === 'parts' ? ['movement'] : []
  const details = [
    ['category', t(record.category)], ['status', record.status && t(record.status)], ['machine', record.machineCode],
    ['brand', record.brand], ['dateScheduled', record.scheduledOn && dateText(record.scheduledOn)],
    ['completedOn', record.completedOn && dateText(record.completedOn)], ['nextServiceOn', record.nextServiceOn && dateText(record.nextServiceOn)],
    ['expense', record.expense != null && inr(record.expense)], ['customerCharge', record.customerCharge != null && inr(record.customerCharge)],
    ['tdsBefore', record.tdsBefore], ['tdsAfter', record.tdsAfter], ['notes', record.notes],
    ['description', record.description], ['priority', record.priority && t(record.priority)], ['resolution', record.resolution],
    ['reportedOn', record.reportedOn && dateText(record.reportedOn)], ['resolvedOn', record.resolvedOn && dateText(record.resolvedOn)],
    ['date', record.occurredOn && dateText(record.occurredOn)], ['amount', record.amount != null && inr(record.amount)],
    ['type', record.capital != null && t(record.capital ? 'capital' : 'operating')],
    ['quantity', record.quantity != null && `${record.quantity} ${record.unit}`], ['minimumQuantity', record.minimumQuantity],
    ['unitCost', record.unitCost != null && inr(record.unitCost)], ['supplier', record.supplier]
  ].filter(([, value]) => value !== false && value != null && value !== '')

  return <>
    <Heading title={`${t(kind)} · ${record.code || record.customerName || record.description}`} />
    <div className="button-row">
      <Link className="secondary action-button" to={`/${kind}`}>{t('back')}</Link>
      {kind === 'parts' && <Link className="secondary action-button" to={`/parts/${id}/edit`}>{t('edit')}</Link>}
      {kind === 'expenses' && !record.serviceId && !record.stockTransactionId &&
        <Link className="secondary action-button" to={`/expenses/${id}/edit`}>{t('correct')}</Link>}
      {record.serviceId && <Link className="secondary action-button" to={`/services/${record.serviceId}`}>{t('openService')}</Link>}
      {actions.map((item) => <button type="button" key={item} className="secondary" onClick={() => setMode(item)}>{t(item)}</button>)}
    </div>
    <dl className="panel record-facts">{details.map(([label, value]) => <div key={label}><dt>{t(label)}</dt><dd>{value}</dd></div>)}</dl>
    {kind === 'services' && customer.data && record.status !== 'CANCELLED' && <MessageComposer
      kind={record.status === 'COMPLETED' ? 'SERVICE_COMPLETION' : 'SERVICE_REMINDER'} contact={customer.data.mobile}
      values={{ customer: customer.data.fullName, reference: `#${id}`, date: dateText(record.completedOn || record.scheduledOn) }} />}
    {mode && <ActionForm key={mode} mode={mode} id={id} kind={kind} record={record} saving={saving} close={() => setMode('')} />}
    {resource.data.parts?.length > 0 && <section className="panel"><h2>{t('usedParts')}</h2><ul>
      {resource.data.parts.map((part) => <li key={part.partId}>{part.name} · {part.quantity} · {inr(part.unitCost)}</li>)}
    </ul></section>}
    {kind === 'parts' && <section className="record-section">
      <h2>{t('stockHistory')}</h2><LoadState resource={movements} empty={!movements.data?.length} />
      <ul className="customer-list">{movements.data?.map((entry) => <li key={entry.id} className="panel">
        <strong>{t(entry.entryType)} · {entry.quantity}</strong><p>{dateText(entry.occurredOn)} · {entry.reason}</p>
      </li>)}</ul>
    </section>}
    {kind === 'services' && <Attachments type="SERVICE" id={id} />}
    {kind === 'expenses' && <Attachments type="EXPENSE" id={id} />}
  </>
}

function ActionForm({ mode, id, kind, record, saving, close }) {
  const { t } = useTranslation()
  const saveOffline = useOfflineAction()
  const [slots, setSlots] = useState([])
  const [movement, setMovement] = useState('PURCHASE')
  const complaint = kind === 'complaints'
  const route = { complete: 'complete', reschedule: 'schedule', changeStatus: 'status', linkService: 'service', movement: 'movements' }[mode]

  function submit(event) {
    const values = formValues(event)
    if (mode === 'complete') {
      if (!window.confirm(t('confirmService'))) return
      const data = new FormData(event.currentTarget)
      const ids = data.getAll('partId')
      const counts = data.getAll('partQuantity')
      values.parts = ids.map((partId, index) => ({ partId, quantity: counts[index] }))
      delete values.partId
      delete values.partQuantity
      for (const key of ['nextServiceOn', 'tdsBefore', 'tdsAfter', 'expense', 'customerCharge']) values[key] ||= null
    }
    if (mode === 'movement') values.unitCost ||= '0'
    const path = `/${kind}/${id}/${route}`
    saving.run((key) => mode === 'complete' ? saveOffline('service', path, values, key) : post(path, values, key),
      JSON.stringify(values))
  }

  return <form className="panel workspace-form" onSubmit={submit}>
    <h2>{t(mode)}</h2>
    {['reschedule', 'linkService', 'complete', 'movement'].includes(mode) &&
      <Field name="date" value={mode === 'reschedule' ? record.scheduledOn : today()} type="date"
        max={mode === 'complete' || mode === 'movement' ? today() : undefined} required />}
    {mode === 'changeStatus' && <>
      <Select name="status" value={record.status} options={complaint ? ['PENDING', 'IN_PROGRESS', 'RESOLVED']
        : ['PENDING', 'SCHEDULED', 'IN_PROGRESS', 'CANCELLED']} required />
      {complaint && <><Select name="priority" value={record.priority} options={priorities} required />
        <Field name="resolution" value={record.resolution} maxLength={1000} /></>}
    </>}
    {mode === 'linkService' && <Select name="category" options={serviceCategories} value="GENERAL" required />}
    {mode === 'movement' && <>
      <Select name="type" options={['PURCHASE', 'USAGE', 'DAMAGE', 'CORRECTION']} value="PURCHASE"
        onChange={(event) => setMovement(event.target.value)} required />
      <Field name="quantity" type="number" min={movement === 'CORRECTION' ? '-1000000' : '1'} max="1000000" required />
      {movement === 'PURCHASE' && <Field name="unitCost" value={record.unitCost} {...money} required />}
      <Field name="reason" maxLength={500} required />
    </>}
    {mode === 'complete' && <>
      <Field name="expense" {...money} /><Field name="customerCharge" {...money} />
      <Field name="tdsBefore" type="number" min="0" max="100000" /><Field name="tdsAfter" type="number" min="0" max="100000" />
      <Field name="nextServiceOn" type="date" /><Field name="notes" value={record.notes} maxLength={1000} />
      {slots.map((slot) => <fieldset key={slot} className="workspace-form">
        <RecordPicker kind="parts" name="partId" label="parts" />
        <Field name="partQuantity" label="quantity" type="number" min="1" max="100000" required />
        <button type="button" className="secondary" onClick={() => setSlots(slots.filter((item) => item !== slot))}>{t('remove')}</button>
      </fieldset>)}
      <button className="secondary" type="button" onClick={() => setSlots([...slots, (slots.at(-1) || 0) + 1])}>{t('usedParts')} +</button>
    </>}
    <SaveButton saving={saving} /><button type="button" className="secondary" onClick={close}>{t('cancel')}</button>
  </form>
}
