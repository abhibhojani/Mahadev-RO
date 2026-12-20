import { useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { post } from './services/api.js'
import { saveDocument } from './documents.js'
import { useOfflineAction } from './AppRuntime.jsx'
import { MessageComposer } from './Communication.jsx'
import { dateText, Field, formValues, Heading, inr, LoadState, RecordPicker, SaveButton, Select, today, useRecords, useSave } from './Records.jsx'

const money = { type: 'number', min: '0', step: '0.01', max: '9999999999.99' }
const methods = ['CASH', 'UPI', 'BANK', 'OTHER']

function Pager({ filters, setFilters, resource }) {
  const { t } = useTranslation()
  if (!filters.page && resource.data?.length !== 50) return null
  return <div className="pagination">
    <button className="secondary" disabled={!filters.page} onClick={() => setFilters({ ...filters, page: filters.page - 1 })}>{t('previous')}</button>
    <button className="secondary" disabled={resource.data?.length !== 50} onClick={() => setFilters({ ...filters, page: filters.page + 1 })}>{t('next')}</button>
  </div>
}

function paramsFor(values) {
  return new URLSearchParams(Object.entries(values).filter(([, value]) => value !== ''))
}

export function Bills() {
  const { t } = useTranslation()
  const [query] = useSearchParams()
  const [filters, setFilters] = useState({ page: 0, customerId: query.get('customer') ?? '' })
  const resource = useRecords(`/bills?${paramsFor(filters)}`)
  return <>
    <Heading title={t('bills')} to="/bills/generate" action={t('generateBill')} />
    <form className="workspace-form inline-filter" onSubmit={(event) => setFilters({ ...filters, ...formValues(event), page: 0 })}>
      <Field name="search" type="search" maxLength={120} />
      <Field name="month" type="month" />
      <Select name="status" options={['UNPAID', 'PARTIALLY_PAID', 'PAID', 'CANCELLED']} />
      <button className="secondary">{t('search')}</button>
    </form>
    <LoadState resource={resource} empty={!resource.data?.length} />
    <ul className="customer-list">{resource.data?.map((bill) => <li className="panel customer-row" key={bill.id}>
      <div><strong>{bill.number} · {bill.customerName}</strong><p>{dateText(bill.periodStart)} · {t(bill.status)} · {inr(bill.remaining)}</p></div>
      <Link className="secondary action-button" to={`/bills/${bill.id}`}>{t('open')}</Link>
    </li>)}</ul>
    <Pager filters={filters} setFilters={setFilters} resource={resource} />
  </>
}

export function GenerateBills() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [query] = useSearchParams()
  const rentalId = query.get('rental')
  const [through, setThrough] = useState(today())
  const [selected, setSelected] = useState(null)
  const resource = useRecords(`/bills/preview?${paramsFor({ through, rentalId: rentalId || '' })}`)
  const saving = useSave((result) => navigate(result.billIds.length === 1 ? `/bills/${result.billIds[0]}` : '/bills', { replace: true }))
  return <>
    <Heading title={t('generateBill')} />
    <form className="workspace-form inline-filter" onSubmit={(event) => { setSelected(null); setThrough(formValues(event).through) }}>
      <Field name="through" type="date" value={through} max={today()} required />
      <button className="secondary">{t('preview')}</button>
    </form>
    <LoadState resource={resource} />
    {resource.data?.length === 0 && <p className="panel">{t('noBillsToGenerate')}</p>}
    {resource.data?.length > 0 && <>
      <ul className="customer-list">{resource.data.map((period) => <li className="panel customer-row" key={`${period.rentalId}/${period.periodStart}`}>
        <div><strong>{period.customerName} · {period.rentalCode}</strong>
          <p>{dateText(period.periodStart)} – {dateText(period.periodEnd)} · {inr(period.rent)}</p></div>
        <button type="button" className="secondary" onClick={() => setSelected(period)}>{t('select')}</button>
      </li>)}</ul>
      <form className="panel workspace-form" key={selected ? `${selected.rentalId}/${selected.periodStart}` : 'all'} onSubmit={(event) => {
        const values = formValues(event)
        const request = { through, rentalId: selected?.rentalId || rentalId, period: selected?.periodStart ?? null,
          additional: values.additional || '0', discount: values.discount || '0' }
        saving.run(() => post('/bills/generate', request), JSON.stringify(request))
      }}>
        {selected && <><p>{selected.customerName} · {dateText(selected.periodStart)}</p>
          <Field name="additional" {...money} /><Field name="discount" {...money} />
          <button type="button" className="secondary" onClick={() => setSelected(null)}>{t('all')}</button></>}
        <SaveButton saving={saving} label="generateBill" />
      </form>
    </>}
  </>
}

function Facts({ facts }) {
  const { t } = useTranslation()
  return <dl className="record-facts">{facts.map(([label, value]) => <div key={label}><dt>{t(label)}</dt><dd>{value || '—'}</dd></div>)}</dl>
}

function DocumentActions({ path, number }) {
  const { t } = useTranslation()
  const actions = useSave()
  return <>
    <button className="secondary" disabled={actions.busy}
      onClick={() => actions.run(() => saveDocument(path, `${number}.pdf`), 'pdf')}>{t('downloadPdf')}</button>
    <button className="secondary" disabled={actions.busy}
      onClick={() => actions.run(() => saveDocument(path, `${number}.pdf`, true), 'share')}>{t('share')}</button>
    {actions.error && <p role="alert" className="error">{t('operationError')}</p>}
  </>
}

export function BillDetail() {
  const { t } = useTranslation()
  const { id } = useParams()
  const navigate = useNavigate()
  const [revision, revise] = useState(0)
  const [showCancel, setShowCancel] = useState(false)
  const [showReplacement, setShowReplacement] = useState(false)
  const resource = useRecords(`/bills/${id}`, revision)
  const saving = useSave(() => { setShowCancel(false); revise((value) => value + 1) })
  const replacing = useSave((result) => { setShowReplacement(false); navigate(`/bills/${result.bill.id}`, { replace: true }) })
  if (!resource.data) return <LoadState resource={resource} />
  const { bill, snapshot, overdue } = resource.data
  return <>
    <Heading title={`${t('invoice')} ${bill.number}`} />
    <div className="button-row no-print">
      <Link className="secondary action-button" to="/bills">{t('back')}</Link>
      <button className="secondary" onClick={() => window.print()}>{t('print')}</button>
      <DocumentActions path={`/bills/${id}/pdf`} number={bill.number} />
      {bill.remaining > 0 && <Link className="secondary action-button" to={`/payments/new?customer=${bill.customerId}&bill=${bill.id}`}>{t('recordPayment')}</Link>}
      {bill.status !== 'CANCELLED' && bill.paid === 0 && <button className="secondary" onClick={() => setShowCancel(!showCancel)}>{t('cancelBill')}</button>}
      {bill.status === 'CANCELLED' && <button className="secondary" onClick={() => setShowReplacement(!showReplacement)}>{t('replaceBill')}</button>}
    </div>
    <article className="panel print-document">
      <h2>{snapshot.businessName}</h2>
      <p>{snapshot.businessAddress} · {snapshot.businessMobile || snapshot.businessEmail}</p>
      <hr />
      <h3>{snapshot.customerName}</h3>
      <p>{snapshot.customerAddress} · {snapshot.customerMobile}</p>
      <Facts facts={[
        ['machine', snapshot.machineCode], ['rentals', snapshot.rentalCode],
        ['period', `${dateText(bill.periodStart)} – ${dateText(bill.periodEnd)}`],
        ['billedOn', dateText(bill.generatedOn)], ['dueOn', dateText(bill.dueOn)], ['status', t(overdue ? 'overdue' : bill.status)],
        ['monthlyRent', inr(bill.rent)], ['additional', inr(bill.additional)], ['discount', inr(bill.discount)], ['tax', inr(bill.tax)],
        ['total', inr(bill.total)], ['previousOutstanding', inr(bill.previousOutstanding)], ['credited', inr(bill.credited)],
        ['paid', inr(bill.paid)], ['outstanding', inr(bill.remaining)]
      ]} />
      {snapshot.paymentInstructions && <p>{t('paymentInstructions')}: {snapshot.paymentInstructions}</p>}
      {snapshot.upiId && <p>UPI: {snapshot.upiId}</p>}
      {snapshot.footer && <p>{snapshot.footer}</p>}
      {bill.cancellationReason && <p>{t('CANCELLED')} · {bill.cancellationReason}</p>}
      {bill.supersedesId && <p><Link to={`/bills/${bill.supersedesId}`}>{t('replaceBill')}</Link> · {bill.correctionReason}</p>}
    </article>
    {bill.remaining > 0 && <MessageComposer kind={overdue ? 'RENT_OVERDUE' : 'RENT_DUE'} contact={snapshot.customerMobile}
      values={{ customer: snapshot.customerName, reference: bill.number, amount: inr(bill.remaining), date: dateText(bill.dueOn) }} />}
    {showCancel && <form className="panel workspace-form no-print" onSubmit={(event) => {
      const values = formValues(event)
      if (window.confirm(t('confirmBillCancel'))) saving.run(() => post(`/bills/${id}/cancel`, values))
    }}>
      <Field name="reason" maxLength={500} required /><SaveButton saving={saving} label="cancelBill" />
    </form>}
    {showReplacement && <form className="panel workspace-form no-print" onSubmit={(event) => {
      const values = formValues(event)
      replacing.run(() => post(`/bills/${id}/replace`, values), JSON.stringify(values))
    }}>
      <Field name="rent" label="monthlyRent" value={bill.rent} {...money} required />
      <Field name="additional" value={bill.additional} {...money} required />
      <Field name="discount" value={bill.discount} {...money} required />
      <Field name="reason" maxLength={500} required />
      <SaveButton saving={replacing} label="replaceBill" />
    </form>}
  </>
}

export function Payments() {
  const { t } = useTranslation()
  const [query] = useSearchParams()
  const [filters, setFilters] = useState({ page: 0, customerId: query.get('customer') ?? '' })
  const resource = useRecords(`/payments?${paramsFor(filters)}`)
  return <>
    <Heading title={t('payments')} to="/payments/new" action={t('recordPayment')} />
    <form className="workspace-form inline-filter" onSubmit={(event) => setFilters({ ...filters, ...formValues(event), page: 0 })}>
      <Field name="from" type="date" /><Field name="to" type="date" />
      <Select name="method" options={methods} /><button className="secondary">{t('search')}</button>
    </form>
    <LoadState resource={resource} empty={!resource.data?.length} />
    <ul className="customer-list">{resource.data?.map((entry) => <li className="panel customer-row" key={entry.id}>
      <div><strong>{entry.customerName} · {inr(entry.amount)}</strong>
        <p>{entry.number} · {t(entry.reversed ? 'REVERSAL' : entry.entryType)} · {dateText(entry.receivedOn)}</p></div>
      <Link className="secondary action-button" to={`/payments/${entry.id}`}>{t('open')}</Link>
    </li>)}</ul>
    <Pager filters={filters} setFilters={setFilters} resource={resource} />
  </>
}

export function AccountSummary({ customerId }) {
  const { t } = useTranslation()
  const resource = useRecords(`/payments/account/${customerId}`)
  return <section className="panel">
    <LoadState resource={resource} />
    {resource.data && <Facts facts={[
      ['outstanding', inr(resource.data.outstanding)], ['advance', inr(resource.data.advance)], ['depositBalance', inr(resource.data.deposit)]
    ]} />}
    <div className="button-row">
      <Link className="secondary action-button" to={`/bills?customer=${customerId}`}>{t('bills')}</Link>
      <Link className="secondary action-button" to={`/payments?customer=${customerId}`}>{t('payments')}</Link>
      <Link className="secondary action-button" to={`/payments/new?customer=${customerId}`}>{t('recordPayment')}</Link>
    </div>
  </section>
}

export function NewPayment() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [query] = useSearchParams()
  const [customer, setCustomer] = useState(query.get('customer'))
  const [mode, setMode] = useState(query.has('bill') ? 'SELECTED' : 'AUTO')
  const resource = useRecords(customer ? `/payments/account/${customer}` : null)
  const savePayment = useOfflineAction()
  const saving = useSave((result) => navigate(result.queued ? '/payments' : `/payments/${result.payment.id}`, { replace: true }))

  function submit(event) {
    const bills = new FormData(event.currentTarget).getAll('billIds')
    const values = formValues(event)
    values.billIds = mode === 'SELECTED' ? bills : []
    saving.run((key) => savePayment('payment', '/payments', values, key), JSON.stringify(values))
  }

  return <>
    <Heading title={t('recordPayment')} />
    <form className="panel workspace-form" onSubmit={submit}>
      <RecordPicker kind="customers" name="customerId" label="customer" fixed={query.get('customer')} onSelect={setCustomer} />
      {customer && <LoadState resource={resource} />}
      {resource.data && <Facts facts={ [['outstanding', inr(resource.data.outstanding)], ['advance', inr(resource.data.advance)]] } />}
      <Field name="amount" {...money} min="0.01" required />
      <Select name="method" value="CASH" options={methods} required />
      <Field name="date" type="date" value={today()} max={today()} required />
      <Select name="allocation" options={['AUTO', 'SELECTED', 'ADVANCE']} value={mode} onChange={(event) => setMode(event.target.value)} required />
      {mode === 'SELECTED' && resource.data?.bills.map((bill) => <label className="action-button" key={bill.id}>
        <input type="checkbox" name="billIds" value={bill.id} defaultChecked={String(bill.id) === query.get('bill')} />
        {bill.number} · {inr(bill.remaining)}
      </label>)}
      <Field name="reference" maxLength={120} />
      <Field name="notes" maxLength={500} />
      <SaveButton saving={saving} label="recordPayment" />
    </form>
  </>
}

export function ReceiptDetail() {
  const { t } = useTranslation()
  const { id } = useParams()
  const navigate = useNavigate()
  const resource = useRecords(`/payments/${id}`)
  const [mode, setMode] = useState('')
  const [releaseBills, setReleaseBills] = useState(false)
  const saving = useSave((result) => { setMode(''); navigate(`/payments/${result.payment.id}`, { replace: true }) })
  if (!resource.data) return <LoadState resource={resource} />
  const { payment, snapshot, availableCredit, refundable } = resource.data
  const canCorrect = payment.entryType === 'RECEIPT' && !payment.reversed
  return <>
    <Heading title={`${t('receipt')} ${payment.number}`} />
    <div className="button-row no-print">
      <Link className="secondary action-button" to="/payments">{t('back')}</Link>
      <button className="secondary" onClick={() => window.print()}>{t('print')}</button>
      <DocumentActions path={`/payments/${id}/pdf`} number={payment.number} />
      {canCorrect && <button className="secondary" onClick={() => setMode('reverse')}>{t('reverse')}</button>}
      {canCorrect && refundable > 0 && <button className="secondary" onClick={() => {
        setReleaseBills(!availableCredit)
        setMode('refund')
      }}>{t('refundPayment')}</button>}
    </div>
    <article className="panel print-document">
      <h2>{snapshot.businessName}</h2><p>{snapshot.businessAddress} · {snapshot.businessMobile}</p>
      <hr /><h3>{snapshot.customerName}</h3><p>{snapshot.customerMobile}</p>
      <Facts facts={[
        ['type', t(payment.reversed ? 'REVERSAL' : payment.entryType)], ['paidOn', dateText(payment.receivedOn)], ['amount', inr(payment.amount)],
        ['method', t(payment.method)], ['reference', payment.reference], ['notes', payment.notes],
        ['outstanding', inr(snapshot.outstandingAtIssue)], ['advance', inr(snapshot.advanceAtIssue)]
      ]} />
      {snapshot.allocations?.length > 0 && <ul>{snapshot.allocations.map((allocation) =>
        <li key={allocation.billNumber}>{allocation.billNumber} · {inr(allocation.amount)}</li>)}</ul>}
    </article>
    {payment.entryType === 'RECEIPT' && !payment.reversed && <MessageComposer kind="PAYMENT_CONFIRMATION" contact={snapshot.customerMobile}
      values={{ customer: snapshot.customerName, reference: payment.number, amount: inr(payment.amount), date: dateText(payment.receivedOn) }} />}
    {mode && <form className="panel workspace-form no-print" key={mode} onSubmit={(event) => {
      const values = formValues(event)
      if (mode === 'reverse' && !window.confirm(t('confirmReverse'))) return
      if (mode === 'refund') values.releaseBills = releaseBills
      saving.run((key) => post(`/payments/${id}/${mode}`, values, key), JSON.stringify(values))
    }}>
      {mode === 'refund' && <><label className="action-button"><input type="checkbox" checked={releaseBills}
        onChange={(event) => setReleaseBills(event.target.checked)} />{t('releaseBills')}</label>
        <Field name="amount" {...money} min="0.01" max={releaseBills ? refundable : availableCredit} required />
        <Select name="method" options={methods} value={payment.method} required /><Field name="date" value={today()} type="date" required max={today()} />
        <Field name="reference" maxLength={120} /></>}
      <Field name="reason" maxLength={500} required />
      <SaveButton saving={saving} label={mode === 'reverse' ? 'reverse' : 'refundPayment'} />
      <button className="secondary" type="button" onClick={() => setMode('')}>{t('cancel')}</button>
    </form>}
  </>
}
