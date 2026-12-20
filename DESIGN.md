# Product and UX Design

## Visual system

Use the requested light blue/white palette: primary `#2563EB`, secondary `#60A5FA`, light `#DBEAFE`, background `#F0F7FF`, text `#1E293B`, secondary text `#64748B`, border `#E2E8F0`, success `#16A34A`, warning `#F59E0B`, error `#DC2626`. Use Inter or similar for English and Noto Sans Gujarati or a suitable fallback. Body text is at least 16px and touch targets at least 44px.

## Navigation

- Mobile fixed bottom bar: Home, Customers, Payments, Services, More.
- Desktop collapsible sidebar: Dashboard, Customers, RO Inventory, Rental Agreements, Bills, Payments, Service & Maintenance, Complaints, Spare Parts, Expenses, Reports, Notifications, Settings.
- More provides access to the remaining modules on mobile.

## Key workflows

### Start a rental

Choose an existing or new customer, choose an available machine, enter install/start date, monthly rent, billing model/day, deposit, and notes. Review a summary, then save. The backend activates the agreement and updates machine status atomically. The first bill follows the agreement's billing rule.

### Collect payment

Search/select customer, show due bills and available advance credit, enter amount/method/date/reference, choose allocation, and review. Saving records the payment and allocations atomically and makes a receipt available. Corrections use a reversal with a reason.

### Cancel rental

Select agreement and effective date, preview final charges and account balance, enter cancellation reason and machine condition, record deposit refund/deductions, then confirm. Historical records remain visible and the machine status is updated atomically.

## Dashboard hierarchy

Show current-month billed and collected rent, outstanding balance, active customers, machine availability, pending service/complaints, and today's tasks first. Secondary cards and charts are period-filtered and loaded from real APIs. Every metric links to its underlying records. Never show fabricated values.

## Interaction rules

- Use clear labels with icons, concise validation messages, and confirmation for cancellation, reversals, and other sensitive actions.
- Replace wide tables with cards or expandable rows on narrow screens.
- Preserve form input after recoverable API errors.
- Indicate offline state and queued/syncing/failed status for offline-capable actions.
- Format INR with Indian grouping and dates as DD/MM/YYYY; display business dates consistently in `Asia/Kolkata`.
- All user-visible strings are localized in English and Gujarati.

## Accessibility

Maintain contrast, keyboard focus, semantic labels, accessible errors, non-color status cues, and screen-reader names for icon-only controls. Provide reduced-motion behavior and never rely on animation to communicate state.
