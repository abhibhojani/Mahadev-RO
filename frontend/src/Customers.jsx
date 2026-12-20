import { useEffect, useState } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { Phone, Plus } from 'lucide-react'
import { customerApi } from './services/api.js'
import { dateText, Field, Heading, LoadState, Select, useRecords, useSave } from './Records.jsx'
import { RentalHistory } from './Inventory.jsx'
import { AccountSummary } from './Finance.jsx'

const phonePattern = '(?:\\+91)?[0-9]{10}'

export function Customers() {
  const { t } = useTranslation()
  const location = useLocation()
  const [filter, setFilter] = useState({ search: '', page: 0 })
  const [result, setResult] = useState(null)
  const [error, setError] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    setResult(null)
    setError(false)
    customerApi.list(filter.search, filter.page, controller.signal, {
      status: filter.status || undefined, area: filter.area, sort: filter.sort || 'RECENT', outstanding: filter.outstanding || undefined
    })
      .then(({ data }) => { if (!controller.signal.aborted) setResult(data) })
      .catch(() => { if (!controller.signal.aborted) setError(true) })
    return () => controller.abort()
  }, [filter])

  function search(event) {
    event.preventDefault()
    const values = Object.fromEntries(new FormData(event.currentTarget))
    setFilter({ ...values, search: values.search.trim(), page: 0 })
  }

  return (
    <>
      <div className="workspace-heading">
        <h1>{t('customers')}</h1>
        <Link className="primary action-button" to="/customers/new"><Plus size={19} />{t('addCustomer')}</Link>
      </div>
      {location.state?.customerCreated && <p role="status">{t('customerCreated')}</p>}
      <form className="workspace-form inline-filter" onSubmit={search} role="search">
        <Field type="search" name="search" label="searchCustomers" maxLength={120} />
        <Field name="area" maxLength={100} />
        <Select name="status" options={['ACTIVE', 'INACTIVE', 'ARCHIVED']} />
        <Select name="outstanding" options={['true', 'false']} />
        <Select name="sort" options={['RECENT', 'NAME', 'BALANCE']} value="RECENT" required />
        <button className="secondary">{t('search')}</button>
      </form>
      {error && <div role="alert" className="notice">
        {t('loadError')} <button className="secondary" onClick={() => setFilter({ ...filter })}>{t('retry')}</button>
      </div>}
      {!error && !result && <p role="status">{t('loading')}</p>}
      {result?.items.length === 0 && <p className="panel">{t('noCustomers')}</p>}
      {result?.items.length > 0 && (
        <ul className="customer-list">
          {result.items.map((customer) => (
            <li className="panel customer-row" key={customer.id}>
              <div>
                <strong>{customer.fullName}</strong>
                <p>{customer.code} · {customer.mobile}</p>
                {[customer.house, customer.building, customer.street, customer.area, customer.city, customer.pinCode]
                  .filter(Boolean).join(', ')}
              </div>
              <div className="button-row">
                <Link className="secondary action-button" to={`/customers/${customer.id}`}>{t('open')}</Link>
                <a className="secondary action-button" href={`tel:${customer.mobile}`}><Phone size={18} />{t('call')}</a>
              </div>
            </li>
          ))}
        </ul>
      )}
      {result && (filter.page > 0 || result.hasNext) && (
        <div className="pagination">
          <button className="secondary" disabled={filter.page === 0} onClick={() => setFilter({ ...filter, page: filter.page - 1 })}>
            {t('previous')}
          </button>
          <button className="secondary" disabled={!result.hasNext} onClick={() => setFilter({ ...filter, page: filter.page + 1 })}>
            {t('next')}
          </button>
        </div>
      )}
    </>
  )
}

const addressFields = [
  ['house', 60], ['building', 120], ['street', 160], ['area', 100], ['city', 100]
]

export function NewCustomer() {
  const { id } = useParams()
  const resource = useRecords(id ? `/customers/${id}` : null)
  if (id && !resource.data) return <LoadState resource={resource} />
  return <CustomerFields key={id} customer={resource.data} />
}

function CustomerFields({ customer }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(false)

  async function submit(event) {
    event.preventDefault()
    const values = Object.fromEntries(new FormData(event.currentTarget))
    setBusy(true)
    setError(false)
    try {
      if (customer) {
        await customerApi.update(customer.id, values)
        navigate(`/customers/${customer.id}`, { replace: true })
      } else {
        await customerApi.create(values)
        navigate('/customers', { replace: true, state: { customerCreated: true } })
      }
    } catch {
      setError(true)
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <div className="workspace-heading">
        <h1>{t(customer ? 'editCustomer' : 'addCustomer')}</h1>
        <Link className="secondary action-button" to={customer ? `/customers/${customer.id}` : '/customers'}>{t('back')}</Link>
      </div>
      <form className="panel workspace-form" onSubmit={submit}>
        <Field name="fullName" value={customer?.fullName} autoComplete="name" required maxLength={120} />
        <label>
          {t('mobile')}
          <input name="mobile" defaultValue={customer?.mobile} type="tel" autoComplete="tel" pattern={phonePattern} maxLength={13} required aria-describedby="phone-help" />
          <span id="phone-help" className="muted">{t('phoneHelp')}</span>
        </label>
        <label>{t('alternateMobile')}<input type="tel" name="alternateMobile" defaultValue={customer?.alternateMobile} pattern={phonePattern} maxLength={13} /></label>
        <details>
          <summary>{t('additionalDetails')}</summary>
          <div className="workspace-form">
            {addressFields.map(([name, limit]) => <Field key={name} name={name} maxLength={limit} value={customer?.[name]} />)}
            <Field name="pinCode" value={customer?.pinCode} inputMode="numeric" pattern="[0-9]{6}" maxLength={6} />
            <Field name="mapsLink" label="addressLink" value={customer?.mapsLink} type="url" maxLength={500} />
            <label>{t('notes')}<textarea name="notes" defaultValue={customer?.notes} rows={3} maxLength={1000} /></label>
          </div>
        </details>
        {error && <p className="error" role="alert">{t('saveError')}</p>}
        <button className="primary" disabled={busy}>{t(busy ? 'loading' : customer ? 'save' : 'saveCustomer')}</button>
      </form>
    </>
  )
}

export function CustomerDetail() {
  const { t } = useTranslation()
  const { id } = useParams()
  const [revision, revise] = useState(0)
  const resource = useRecords(`/customers/${id}`, revision)
  const activity = useRecords(`/customers/${id}/activity`, revision)
  const saving = useSave(() => revise((value) => value + 1))
  const customer = resource.data
  if (!customer) return <LoadState resource={resource} />
  const mobile = customer.mobile.startsWith('+') ? customer.mobile.slice(1) : `91${customer.mobile}`
  const address = ['house', 'building', 'street', 'area', 'city', 'pinCode'].map((key) => customer[key]).filter(Boolean).join(', ')
  return <>
    <Heading title={customer.fullName} to={`/customers/${id}/edit`} action={t('edit')} />
    <div className="button-row">
      <Link className="secondary action-button" to="/customers">{t('back')}</Link>
      <a className="secondary action-button" href={`tel:${customer.mobile}`}>{t('call')}</a>
      <a className="secondary action-button" href={`https://wa.me/${mobile}`} target="_blank" rel="noreferrer">{t('whatsapp')}</a>
      {customer.status === 'ACTIVE' && <Link className="secondary action-button" to={`/rentals/new?customer=${id}`}>{t('assignMachine')}</Link>}
      {customer.mapsLink && <a className="secondary action-button" href={customer.mapsLink} target="_blank" rel="noreferrer">{t('addressLink')}</a>}
    </div>
    <dl className="panel record-facts">
      {[
        ['customer', customer.code], ['status', t(customer.status)], ['mobile', customer.mobile],
        ['alternateMobile', customer.alternateMobile], ['registrationDate', dateText(customer.registrationDate)],
        ['additionalDetails', address], ['notes', customer.notes]
      ].map(([name, value]) => <div key={name}><dt>{t(name)}</dt><dd>{value || '—'}</dd></div>)}
    </dl>
    <div className="button-row record-section">
      {['ACTIVE', 'INACTIVE', 'ARCHIVED'].filter((status) => status !== customer.status).map((status) =>
        <button key={status} className="secondary" disabled={saving.busy} onClick={() => {
          if (status !== 'ARCHIVED' || window.confirm(t('confirmArchive'))) saving.run(() => customerApi.status(id, status), status)
        }}>{t(status === 'ARCHIVED' ? 'archive' : status)}</button>
      )}
    </div>
    {saving.error && <p role="alert" className="error">{t(saving.error, { defaultValue: t('operationError') })}</p>}
    <AccountSummary customerId={id} />
    <div className="record-section button-row">
      <Link className="secondary action-button" to={`/services?customer=${id}`}>{t('services')}</Link>
      <Link className="secondary action-button" to={`/complaints?customer=${id}`}>{t('complaints')}</Link>
      <Link className="secondary action-button" to={`/reports?kind=ACCOUNT_STATEMENT&customer=${id}`}>{t('ACCOUNT_STATEMENT')}</Link>
    </div>
    <RentalHistory customerId={id} />
    {activity.data?.length > 0 && <section className="record-section">
      <h2>{t('activity')}</h2>
      <ul className="customer-list">{activity.data.map((entry, index) => <li className="panel" key={index}>
        {dateText(entry.createdAt)} · {t(entry.eventType)}
      </li>)}</ul>
    </section>}
  </>
}
