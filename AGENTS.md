# AquaRent Project Instructions

- Follow the approved project stack documented in `ARCHITECTURE.md`; do not introduce services or dependencies without a business need.
- Never commit secrets, populated `.env` files, or real customer data. Use synthetic development fixtures.
- Store financial values exactly as specified in `DATABASE.md`; never use floating-point arithmetic for money.
- Treat payment, ledger, deposit, and audit history as append-only. Correct mistakes through reasoned reversing entries.
- Perform financial and inventory state transitions transactionally, with database constraints and audit records.
- Validate and authorize each protected endpoint; document and test it.
- Do not use placeholder dashboard values or decorative/nonfunctional buttons. Completed screens call real endpoints.
- Localize user-visible text in English and Gujarati.
- Do not claim unimplemented or untested features as complete.
- Update `IMPLEMENTATION_PLAN.md` and `docs/CHANGELOG.md` at every phase boundary.

## Definition of done

The implemented stack builds, its static analysis and automated tests pass, endpoint examples are documented, core business rules have coverage, and the work is recorded in `docs/CHANGELOG.md`.
