import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { post, put } from './services/api.js'
import { dateText, formValues, LoadState, SaveButton, useRecords, useSave } from './Records.jsx'

const templateTypes = ['RENT_DUE', 'RENT_OVERDUE', 'PAYMENT_CONFIRMATION', 'SERVICE_REMINDER', 'SERVICE_COMPLETION', 'RENTAL_CANCELLATION']
const reminderTypes = ['rentReminders', 'serviceReminders', 'stockReminders', 'complaintReminders']
const apiRoot = import.meta.env.VITE_API_BASE_URL || '/api/v1'

export function MessageComposer({ kind, contact, values }) {
  const { t, i18n } = useTranslation()
  const [body, setBody] = useState(null)
  const [opened, setOpened] = useState(false)
  const [locale, setLocale] = useState(i18n.resolvedLanguage)
  const messages = useRecords(opened ? '/settings/messages' : null)
  const number = contact?.startsWith('+') ? contact.slice(1) : `91${contact || ''}`
  if (!contact) return null
  if (!opened) return <button className="secondary no-print" type="button" onClick={() => setOpened(true)}>{t('whatsapp')}</button>
  const template = messages.data?.find((entry) => entry.kind === kind && entry.locale === locale)
  const generated = template?.body.replace(/\{(customer|reference|amount|date)\}/g, (_, key) => values[key] ?? '') || ''
  return <section className="panel workspace-form no-print">
    <h2>{t('composeMessage')}</h2>
    <LoadState resource={messages} />
    {messages.data && <>
      <label>{t('language')}<select value={locale} onChange={(event) => { setLocale(event.target.value); setBody(null) }}>
        <option value="en">English</option><option value="gu">ગુજરાતી</option>
      </select></label>
      <label>{t('message')}<textarea rows={5} maxLength={1200} value={body ?? generated} onChange={(event) => setBody(event.target.value)} /></label>
      {(body ?? generated).trim() && <a className="primary action-button"
        href={`https://wa.me/${number}?text=${encodeURIComponent(body ?? generated)}`} target="_blank" rel="noreferrer">{t('openWhatsapp')}</a>}
    </>}
    <button className="secondary" type="button" onClick={() => { setOpened(false); setBody(null) }}>{t('cancel')}</button>
  </section>
}

export function MessageSettings() {
  const { t, i18n } = useTranslation()
  const [kind, setKind] = useState(templateTypes[0])
  const [locale, setLocale] = useState(i18n.resolvedLanguage)
  const [revision, revise] = useState(0)
  const [saved, setSaved] = useState(false)
  const resource = useRecords('/settings/messages', revision)
  const template = resource.data?.find((record) => record.kind === kind && record.locale === locale)
  const saving = useSave(() => { setSaved(true); revise((value) => value + 1) })
  return <form className="panel workspace-form" onSubmit={(event) => {
    const values = formValues(event)
    setSaved(false)
    saving.run(() => put(`/settings/messages/${kind}/${locale}`, values), JSON.stringify(values))
  }}>
    <h2>{t('messageTemplates')}</h2>
    <LoadState resource={resource} />
    {template && <>
      <label>{t('type')}<select value={kind} onChange={(event) => { setKind(event.target.value); setSaved(false) }}>
        {templateTypes.map((type) => <option key={type} value={type}>{t(type)}</option>)}
      </select></label>
      <label>{t('language')}<select value={locale} onChange={(event) => { setLocale(event.target.value); setSaved(false) }}>
        <option value="en">English</option><option value="gu">ગુજરાતી</option>
      </select></label>
      <label>{t('message')}<textarea key={`${kind}/${locale}`} name="body" defaultValue={template.body} maxLength={700} rows={5} required /></label>
      <p className="muted">{t('templateFields')} {'{customer} {reference} {amount} {date}'}</p>
      {saved && <p role="status">{t('profileSaved')}</p>}
      <SaveButton saving={saving} />
    </>}
  </form>
}

export function ReminderSettings() {
  const { t } = useTranslation()
  const settings = useRecords('/settings/reminders')
  const backups = useRecords('/settings/backups')
  const [saved, setSaved] = useState(false)
  const saving = useSave(() => { setSaved(true); settings.retry() })
  return <>
    <form className="panel workspace-form" onSubmit={(event) => {
      const values = formValues(event)
      const request = Object.fromEntries(reminderTypes.map((kind) => [kind, values[kind] === 'on']))
      setSaved(false)
      saving.run(() => put('/settings/reminders', request), JSON.stringify(request))
    }}>
      <h2>{t('notifications')}</h2>
      <LoadState resource={settings} />
      {settings.data && <>
        {reminderTypes.map((kind) => <label key={kind} className="action-button">
          <input name={kind} type="checkbox" defaultChecked={settings.data[kind]} />{t(kind)}
        </label>)}
        {saved && <p role="status">{t('profileSaved')}</p>}
        <SaveButton saving={saving} />
      </>}
    </form>
    <section className="panel">
      <h2>{t('backupHistory')}</h2>
      <LoadState resource={backups} empty={!backups.data?.length} />
      {backups.data?.map((entry) => <p key={entry.id}>{dateText(entry.createdAt)} · {t(`BACKUP_${entry.status}`)}</p>)}
    </section>
  </>
}

export function Attachments({ type, id }) {
  const { t } = useTranslation()
  const [revision, revise] = useState(0)
  const resource = useRecords(`/attachments/${type}/${id}`, revision)
  const saving = useSave(() => revise((value) => value + 1))
  const images = resource.data?.filter((entry) => entry.mediaType === 'image/png') ?? []
  return <section className="record-section">
    <h2>{t(type === 'LOGO' ? 'logo' : 'attachments')}</h2>
    <LoadState resource={resource} />
    {images.slice(0, type === 'LOGO' ? 1 : 6).map((entry) => <img className="attachment-preview" key={entry.id}
      src={`${apiRoot}/attachments/file/${entry.id}`} alt={t(type === 'LOGO' ? 'logo' : 'attachments')} loading="lazy" />)}
    {resource.data?.filter((entry) => entry.mediaType === 'application/pdf').map((entry) =>
      <p key={entry.id}><a className="secondary action-button" href={`${apiRoot}/attachments/file/${entry.id}`}>
        {t('downloadPdf')} · {dateText(entry.createdAt)}
      </a></p>)}
    <form key={revision} className="workspace-form no-print" onSubmit={(event) => {
      event.preventDefault()
      const form = new FormData(event.currentTarget)
      saving.run(() => post(`/attachments/${type}/${id}`, form), 'upload')
    }}>
      <label>{t('file')}<input name="file" type="file" accept={`image/png,image/jpeg${type === 'EXPENSE' ? ',application/pdf' : ''}`} required /></label>
      <SaveButton saving={saving} label="upload" />
    </form>
  </section>
}
