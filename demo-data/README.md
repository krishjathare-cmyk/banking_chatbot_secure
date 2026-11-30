# Synthetic agent demo data

The seed creates five customers, five linked accounts, and 50 completed
peer-to-peer transfers through the banking application's APIs. Descriptions
include groceries, rent, utilities, travel, subscriptions, gifts, and refunds.
The application also creates its normal registration/transfer notifications.

All email addresses use the reserved `example.test` domain. Demo passwords are
generated locally and saved in `.local-tools/demo-data.json`, which Git ignores.
The CSV contains no passwords. Existing customers and accounts are not used.

Run from the repository root:

```powershell
python scripts/seed_demo.py
python scripts/seed_demo.py --execute
```

The first command prepares a preview without writing to the API. The second
executes the saved plan. Rerunning reuses that plan and reconciles completed
transfer markers. If a transfer's outcome is uncertain, it stops instead of
blindly sending a duplicate. Do not delete the private state file and rerun
unless you deliberately want a new batch of demo accounts.

Read-only seed verification:

```powershell
python scripts/seed_demo.py --verify-only
```

Verification checks all 50 transfer IDs, account balances, and that anonymous
requests receive `401` while cross-customer account requests receive `403`.
A report is saved at `.local-tools/demo-data-report.json`.

Transactions receive the application's current server timestamp. This seed
does not backdate records, create failed/pending transfers, or add new schema
fields. Seeded balances start at 5000 per account and only completed transfers
change those balances. Amounts have two decimal places.
