-- Existing PostgreSQL demo only. Take a database snapshot first.
-- Run with the previous backend stopped, before deploying v2.
-- This script preserves all account/auth/transaction rows and IDs.
BEGIN;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM account WHERE balance IS NULL OR balance::text IN ('NaN','Infinity','-Infinity') OR balance < 0) THEN
    RAISE EXCEPTION 'Invalid legacy account balance; investigate before conversion';
  END IF;
  IF EXISTS (SELECT 1 FROM transactions WHERE amount IS NULL OR amount::text IN ('NaN','Infinity','-Infinity') OR amount <= 0) THEN
    RAISE EXCEPTION 'Invalid legacy transaction amount; investigate before conversion';
  END IF;
  IF EXISTS (SELECT lower(username) FROM auth GROUP BY lower(username) HAVING count(*) > 1) THEN
    RAISE EXCEPTION 'Legacy usernames differ only in case; resolve identities before enabling case-insensitive sign-in';
  END IF;
  IF EXISTS (SELECT lower(email) FROM auth WHERE email IS NOT NULL GROUP BY lower(email) HAVING count(*) > 1) THEN
    RAISE EXCEPTION 'Legacy email addresses differ only in case; resolve before upgrade';
  END IF;
END $$;
ALTER TABLE account ALTER COLUMN balance TYPE numeric(19,2) USING round(balance::numeric,2);
ALTER TABLE transactions ALTER COLUMN amount TYPE numeric(19,2) USING round(amount::numeric,2);
CREATE UNIQUE INDEX IF NOT EXISTS bank_username_canonical ON auth (lower(username));
CREATE UNIQUE INDEX IF NOT EXISTS bank_email_canonical ON auth (lower(email));
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='bank_balance_nonnegative' AND conrelid='account'::regclass) THEN
    ALTER TABLE account ADD CONSTRAINT bank_balance_nonnegative CHECK (balance >= 0 AND balance < 1000000000000);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='bank_transaction_positive' AND conrelid='transactions'::regclass) THEN
    ALTER TABLE transactions ADD CONSTRAINT bank_transaction_positive CHECK (amount > 0 AND amount < 1000000000000);
  END IF;
END $$;
COMMIT;
