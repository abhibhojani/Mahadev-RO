import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import { en, gu } from './workspaceStrings.js'
import { operationStrings } from './operationsStrings.js'
import { financeStrings } from './financeStrings.js'
import { serviceStrings } from './serviceStrings.js'
import { analyticsStrings } from './analyticsStrings.js'

i18n.use(initReactI18next).init({
  resources: {
    en: { translation: { home: 'Home', customers: 'Customers', payments: 'Payments', services: 'Services', more: 'More', dashboard: 'Dashboard', welcome: 'Your business at a glance', month: 'This month', billed: 'Rent billed', collected: 'Rent collected', outstanding: 'Outstanding', activeCustomers: 'Active customers', availableMachines: 'Available machines', pendingServices: 'Pending services', quickActions: 'Quick actions', addCustomer: 'Add customer', assignMachine: 'Assign RO', recordPayment: 'Record payment', generateBill: 'Generate bill', recentActivity: 'Recent activity', noActivity: 'Activity will appear here as you use Mahadev RO.', signIn: 'Sign in', ownerLogin: 'Owner login', username: 'Username', password: 'Password', login: 'Log in', loginError: 'Unable to sign in. Check your details and try again.' } },
    gu: { translation: { home: 'હોમ', customers: 'ગ્રાહકો', payments: 'ચુકવણીઓ', services: 'સર્વિસ', more: 'વધુ', dashboard: 'ડેશબોર્ડ', welcome: 'તમારા વ્યવસાયની ઝલક', month: 'આ મહિનો', billed: 'ભાડાનું બિલ', collected: 'ભાડું વસૂલ્યું', outstanding: 'બાકી રકમ', activeCustomers: 'સક્રિય ગ્રાહકો', availableMachines: 'ઉપલબ્ધ મશીનો', pendingServices: 'બાકી સર્વિસ', quickActions: 'ઝડપી કાર્યો', addCustomer: 'ગ્રાહક ઉમેરો', assignMachine: 'RO ફાળવો', recordPayment: 'ચુકવણી નોંધો', generateBill: 'બિલ બનાવો', recentActivity: 'તાજેતરની પ્રવૃત્તિ', noActivity: 'Mahadev RO વાપરતા પ્રવૃત્તિ અહીં દેખાશે.', signIn: 'સાઇન ઇન', ownerLogin: 'માલિક લૉગિન', username: 'વપરાશકર્તા નામ', password: 'પાસવર્ડ', login: 'લૉગિન', loginError: 'સાઇન ઇન થઈ શક્યું નથી. વિગતો તપાસો.' } }
  },
  lng: localStorage.getItem('aurarent-language') || 'en',
  fallbackLng: 'en',
  interpolation: { escapeValue: false }
})

i18n.addResourceBundle('en', 'translation', { ...en, ...operationStrings(0), ...financeStrings(0), ...serviceStrings(0), ...analyticsStrings(0) }, true, true)
i18n.addResourceBundle('gu', 'translation', { ...gu, ...operationStrings(1), ...financeStrings(1), ...serviceStrings(1), ...analyticsStrings(1) }, true, true)
i18n.on('languageChanged', (language) => {
  document.documentElement.lang = language
  localStorage.setItem('aurarent-language', language)
})
document.documentElement.lang = i18n.language || 'en'

export default i18n
