import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { put } from './services/api.js'
import { Field, formValues, LoadState, SaveButton, Select, useRecords, useSave } from './Records.jsx'
import { Attachments } from './Communication.jsx'

const textFields = [
  ['businessName', 160, true], ['ownerName', 120], ['mobile', 20], ['email', 160, false, 'email'],
  ['address', 500], ['upiId', 120], ['paymentInstructions', 500], ['invoiceFooter', 500], ['taxLabel', 40]
]

export function BusinessProfile() {
  const { t, i18n } = useTranslation()
  const profile = useRecords('/settings')
  const [saved, markSaved] = useState(false)
  const saving = useSave(() => {
    markSaved(true)
    window.dispatchEvent(new Event('aquarent-settings-saved'))
  })
  const config = profile.data
  if (!config) return <LoadState resource={profile} />
  return <><form className="panel workspace-form" onSubmit={(event) => {
    const values = formValues(event)
    values.locale = i18n.resolvedLanguage
    values.automaticBilling = values.automaticBilling === 'on'
    markSaved(false)
    saving.run(() => put('/settings', values), JSON.stringify(values))
  }}>
    <h2>{t('businessProfile')}</h2>
    {textFields.map(([name, maxLength, required, type]) => <Field key={name} name={name}
      label={name === 'address' ? 'businessAddress' : name} type={type || 'text'} value={config[name]} maxLength={maxLength} required={required} />)}
    <Field name="invoicePrefix" value={config.invoicePrefix} maxLength={12} pattern="[A-Z0-9]{1,12}" required />
    <Field name="receiptPrefix" value={config.receiptPrefix} maxLength={12} pattern="[A-Z0-9]{1,12}" required />
    <Field name="taxPercent" value={config.taxPercent} type="number" min="0" max="100" step="0.01" required />
    <Field name="defaultRent" value={config.defaultRent} type="number" min="0" max="9999999999.99" step="0.01" required />
    <Field name="defaultDeposit" value={config.defaultDeposit} type="number" min="0" max="9999999999.99" step="0.01" required />
    <Select name="defaultBillingModel" label="billingModel" value={config.defaultBillingModel} options={['CALENDAR', 'ANNIVERSARY']} required />
    <Field name="defaultBillingDay" label="billingDay" value={config.defaultBillingDay} type="number" min="1" max="31" required />
    <Field name="defaultDueDays" label="dueDays" value={config.defaultDueDays} type="number" min="0" max="60" required />
    <label className="action-button"><input name="automaticBilling" type="checkbox" defaultChecked={config.automaticBilling} />{t('automaticBilling')}</label>
    {saved && <p role="status">{t('profileSaved')}</p>}
    <SaveButton saving={saving} />
  </form>
    {config.id && <div className="panel"><Attachments type="LOGO" id={config.id} /></div>}
  </>
}
