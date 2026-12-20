import { useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { post } from './services/api.js'
import { dateText, Field, formValues, Heading, inr, LoadState, RecordPicker, SaveButton, Select, today, useRecords, useSave } from './Records.jsx'
import { MessageComposer } from './Communication.jsx'

const moneyInput = { type: 'number', min: '0', step: '0.01', max: '9999999999.99' }

export function Rentals() {
  const { t } = useTranslation()
  const [filter, setFilter] = useState({ status: '', page: 0 })
  const resource = useRecords(`/rentals?${new URLSearchParams(filter)}`)
  return <>
    <Heading title={t('rentals')} to="/rentals/new" action={t('assignMachine')} />
    <form className="workspace-form inline-filter" onSubmit={(event) => setFilter({ ...formValues(event), page: 0 })}>
      <Select name="status" options={['ACTIVE', 'SUSPENDED', 'TERMINATED']} />
      <button className="secondary">{t('search')}</button>
    </form>
    <LoadState resource={resource} empty={!resource.data?.length} />
    <ul className="customer-list">{resource.data?.map((rental) => <li key={rental.id} className="panel customer-row">
      <div><strong>{rental.customerName}</strong><p>{rental.code} · {rental.machineCode} · {t(rental.status)}</p></div>
      <Link to={`/rentals/${rental.id}`} className="secondary action-button">{t('open')}</Link>
    </li>)}</ul>
    {(filter.page > 0 || resource.data?.length === 50) && <div className="pagination">
      <button className="secondary" disabled={!filter.page} onClick={() => setFilter({ ...filter, page: filter.page - 1 })}>{t('previous')}</button>
      <button className="secondary" disabled={resource.data?.length !== 50} onClick={() => setFilter({ ...filter, page: filter.page + 1 })}>{t('next')}</button>
    </div>}
  </>
}

export function NewRental() {
  const profile = useRecords('/settings')
  if (!profile.data) return <LoadState resource={profile} />
  return <RentalFields settings={profile.data} />
}

function RentalFields({ settings }) {
  const { t } = useTranslation()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const [model, setModel] = useState(settings.defaultBillingModel)
  const saving = useSave((rental) => navigate(`/rentals/${rental.id}`, { replace: true }))

  function submit(event) {
    const values = formValues(event)
    values.prorate = values.prorate === 'on'
    values.billingDay ||= '1'
    values.securityDeposit ||= '0'
    values.depositReceived ||= '0'
    saving.run((key) => post('/rentals', values, key), JSON.stringify(values))
  }

  return <>
    <Heading title={t('assignMachine')} />
    <form className="panel workspace-form" onSubmit={submit}>
      <RecordPicker name="customerId" kind="customers" label="customer" fixed={params.get('customer')} active />
      <RecordPicker name="machineId" kind="machines" label="machine" fixed={params.get('machine')} active />
      <Field name="installationDate" value={today()} type="date" max={today()} required />
      <Field name="startDate" value={today()} type="date" max={today()} required />
      <Field name="monthlyRent" value={settings.defaultRent || ''} {...moneyInput} min="0.01" required />
      <Field name="securityDeposit" value={settings.defaultDeposit} {...moneyInput} />
      <Field name="depositReceived" {...moneyInput} />
      <Select name="billingModel" value={settings.defaultBillingModel} options={['CALENDAR', 'ANNIVERSARY']} onChange={(event) => setModel(event.target.value)} required />
      {model === 'CALENDAR' && <Field name="billingDay" type="number" min="1" max="31" value={settings.defaultBillingDay} required />}
      <Field name="dueDays" type="number" min="0" max="60" value={settings.defaultDueDays} required />
      <Select name="monthEndRule" value="CLAMP" options={['CLAMP', 'NEXT_MONTH']} required />
      <label className="action-button"><input type="checkbox" name="prorate" />{t('prorate')}</label>
      <label>{t('notes')}<textarea name="notes" rows={3} maxLength={1000} /></label>
      <SaveButton saving={saving} />
    </form>
  </>
}

export function RentalDetail() {
  const { t } = useTranslation()
  const { id } = useParams()
  const [revision, revise] = useState(0)
  const [mode, setMode] = useState('')
  const [closeDate, setCloseDate] = useState(today())
  const resource = useRecords(`/rentals/${id}`, revision)
  const deposits = useRecords(`/rentals/${id}/deposits`, revision)
  const rental = resource.data
  const customer = useRecords(rental?.status === 'TERMINATED' ? `/customers/${rental.customerId}` : null)
  const quote = useRecords(mode === 'close' && closeDate ? `/rentals/${id}/cancellation-quote?date=${closeDate}` : null)
  const saving = useSave(() => { setMode(''); revise((value) => value + 1) })
  if (!rental) return <LoadState resource={resource} />

  function saveDeposit(event) {
    const values = formValues(event)
    saving.run((key) => post(`/rentals/${id}/deposits`, values, key), JSON.stringify(values))
  }

  function close(event) {
    const values = formValues(event)
    if (!window.confirm(t('confirmRental'))) return
    values.refund ||= '0'
    values.deduction ||= '0'
    saving.run(() => post(`/rentals/${id}/cancel`, values), JSON.stringify(values))
  }

  return <>
    <Heading title={`${rental.code} · ${rental.customerName}`} />
    <div className="button-row">
      <Link className="secondary action-button" to="/rentals">{t('back')}</Link>
      <Link className="secondary action-button" to={`/bills/generate?rental=${id}`}>{t('generateBill')}</Link>
      {rental.status !== 'TERMINATED' && <>
        <button className="secondary" disabled={saving.busy} onClick={() => saving.run(() =>
          post(`/rentals/${id}/status`, { status: rental.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE' }), 'status')}>
          {t(rental.status === 'ACTIVE' ? 'suspend' : 'resume')}
        </button>
        <button className="secondary" onClick={() => setMode('close')}>{t('cancelRental')}</button>
      </>}
    </div>
    {!mode && saving.error && <p className="error" role="alert">{t(saving.error, { defaultValue: t('operationError') })}</p>}
    <dl className="panel record-facts">
      {[
        ['status', t(rental.status)], ['machine', <Link to={`/machines/${rental.machineId}`}>{rental.machineCode}</Link>],
        ['installationDate', dateText(rental.installationDate)], ['startDate', dateText(rental.startDate)],
        ['monthlyRent', inr(rental.monthlyRent)], ['securityDeposit', inr(rental.securityDeposit)],
        ['billingModel', `${t(rental.billingModel)} · ${rental.billingDay}`], ['dueDays', rental.dueDays],
        ...(rental.cancellationDate ? [['date', dateText(rental.cancellationDate)], ['reason', rental.cancellationReason]] : [])
      ].map(([name, text]) => <div key={name}><dt>{t(name)}</dt><dd>{text}</dd></div>)}
    </dl>
    {customer.data && <MessageComposer kind="RENTAL_CANCELLATION" contact={customer.data.mobile}
      values={{ customer: customer.data.fullName, reference: rental.code, date: dateText(rental.cancellationDate) }} />}
    {mode === 'close' && <form className="panel workspace-form" onSubmit={close}>
      <h2>{t('cancelRental')}</h2>
      <Field name="date" type="date" value={closeDate} min={rental.startDate} max={today()} required
        onChange={(event) => setCloseDate(event.target.value)} />
      {closeDate && <LoadState resource={quote} />}
      {quote.data && <dl className="record-facts">{[
        ['outstanding', quote.data.billing.outstanding], ['advance', quote.data.billing.advance],
        ['finalCharges', quote.data.billing.newCharges], ['finalCredits', quote.data.billing.credits],
        ['depositBalance', quote.data.depositHeld]
      ].map(([label, amount]) => <div key={label}><dt>{t(label)}</dt><dd>{inr(amount)}</dd></div>)}</dl>}
      <Field name="reason" required maxLength={500} />
      <Select name="returnStatus" label="status" value="AVAILABLE" options={['AVAILABLE', 'MAINTENANCE']} required />
      <Field name="condition" maxLength={120} required />
      <Field name="refund" {...moneyInput} />
      <Field name="deduction" {...moneyInput} />
      <Field name="deductionReason" maxLength={500} />
      <SaveButton saving={saving} label="confirm" />
      <button type="button" className="secondary" onClick={() => setMode('')}>{t('cancel')}</button>
    </form>}
    <section className="record-section">
      <h2>{t('deposits')}</h2>
      <LoadState resource={deposits} />
      {deposits.data && <><p>{t('depositBalance')}: <strong>{inr(deposits.data.balance)}</strong></p>
        <button className="secondary" onClick={() => setMode('deposit')}>{t('addDeposit')}</button>
        {mode === 'deposit' && <form className="panel workspace-form" onSubmit={saveDeposit}>
          <Select name="type" options={rental.status === 'TERMINATED' ? ['REFUNDED', 'DEDUCTION'] : ['COLLECTED', 'REFUNDED', 'DEDUCTION']} required />
          <Field name="amount" {...moneyInput} required min="0.01" />
          <Field name="date" type="date" value={today()} max={today()} required />
          <Field name="reason" required maxLength={500} />
          <SaveButton saving={saving} />
          <button type="button" className="secondary" onClick={() => setMode('')}>{t('cancel')}</button>
        </form>}
        <ul className="customer-list">{deposits.data.transactions.map((entry) => <li className="panel" key={entry.id}>
          <strong>{t(entry.entryType)} · {inr(entry.amount)}</strong><p>{dateText(entry.occurredOn)} · {entry.reason}</p>
        </li>)}</ul>
      </>}
    </section>
  </>
}
