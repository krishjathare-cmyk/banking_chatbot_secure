"""Create synthetic customers and transfers through the banking demo API.

Without --execute this only prepares a local plan. Credentials and progress
are saved under the git-ignored .local-tools directory. Completed transfers
are reconciled by a unique description before any new transfer is submitted.
"""

import argparse
import base64
import csv
import json
import secrets
import sys
from datetime import datetime, timezone
from decimal import Decimal
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import urlparse
from urllib.request import HTTPRedirectHandler, Request, build_opener

ROOT = Path(__file__).resolve().parents[1]
STATE_FILE = ROOT / ".local-tools" / "demo-data.json"
REPORT_FILE = ROOT / ".local-tools" / "demo-data-report.json"
CSV_FILE = ROOT / "demo-data" / "transactions.csv"
BASE_URL = "https://banking-chatbot-secure.onrender.com"
CENT = Decimal("0.01")


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, request, fp, code, message, headers, new_url):
        raise RuntimeError("API redirect refused; check the configured backend origin")


class Api:
    def __init__(self, base_url):
        parsed = urlparse(base_url)
        if parsed.scheme != "https" or parsed.path not in ("", "/") or parsed.query or parsed.fragment or parsed.username or parsed.password:
            raise ValueError("Use an HTTPS backend origin without a path or credentials")
        self.base_url = base_url.rstrip("/")
        self.opener = build_opener(NoRedirect())

    def call(self, method, path, data=None, user=None, statuses=(200,)):
        headers = {"Accept": "application/json"}
        if user:
            credentials = f"{user['username']}:{user['password']}".encode()
            headers["Authorization"] = "Basic " + base64.b64encode(credentials).decode()
        body = None
        if data is not None:
            headers["Content-Type"] = "application/json"
            body = json.dumps(data).encode()
        request = Request(self.base_url + path, data=body, headers=headers, method=method)
        try:
            response = self.opener.open(request, timeout=60)
        except HTTPError as error:
            response = error
        with response:
            status = response.code
            content = response.read().decode()
        if status not in statuses:
            raise RuntimeError(f"{method} {path} returned HTTP {status}")
        try:
            return status, json.loads(content) if content else None
        except json.JSONDecodeError:
            return status, content


def save(state):
    STATE_FILE.parent.mkdir(parents=True, exist_ok=True)
    temporary = STATE_FILE.with_suffix(".tmp")
    temporary.write_text(json.dumps(state, indent=2) + "\n", encoding="utf-8")
    temporary.replace(STATE_FILE)


def make_plan(base_url):
    suffix = secrets.token_hex(4)
    labels = ["alex", "maya", "sam", "nina", "omar"]
    purposes = ["Groceries reimbursement", "Rent share", "Utilities contribution", "Dinner split",
                "Travel reimbursement", "Subscription share", "Gift contribution", "Shared purchase refund",
                "Weekend activity split", "Internet bill share"]
    users = [{"username": f"demo_{label}_{suffix}", "email": f"demo_{label}_{suffix}@example.test",
              "password": "Demo!" + secrets.token_urlsafe(12), "opening_balance": "5000.00"}
             for label in labels]
    transfers = []
    balances = [Decimal("5000.00") for _ in users]
    for index in range(50):
        source = index % 5
        target = (source + 1 + (index // 5) % 4) % 5
        amount = (Decimal(12 + (index * 37) % 387) + Decimal((index * 19) % 100) / 100).quantize(CENT)
        balances[source] -= amount
        balances[target] += amount
        if balances[source] < 0:
            raise RuntimeError("Generated plan would overdraw a demo account")
        transfers.append({"index": index + 1, "source": source, "target": target, "amount": str(amount),
                          "description": f"[agent-demo:{suffix}:{index + 1:03d}] {purposes[(index // 5 + source) % 10]}"})
    assert len(users) == 5 and len(transfers) == 50 and sum(balances) == Decimal("25000.00")
    for user, balance in zip(users, balances):
        user["expected_balance"] = str(balance.quantize(CENT))
    return {"version": 1, "base_url": base_url, "batch": suffix,
            "created_at": datetime.now(timezone.utc).isoformat(), "users": users,
            "transfers": transfers, "pending_transfer": None}


def export_csv(state):
    CSV_FILE.parent.mkdir(parents=True, exist_ok=True)
    with CSV_FILE.open("w", newline="", encoding="utf-8") as output:
        writer = csv.DictWriter(output, fieldnames=["index", "from_username", "to_username", "amount",
                                                       "description", "transaction_id", "timestamp", "status"])
        writer.writeheader()
        for transfer in state["transfers"]:
            writer.writerow({"index": transfer["index"], "from_username": state["users"][transfer["source"]]["username"],
                             "to_username": state["users"][transfer["target"]]["username"], "amount": transfer["amount"],
                             "description": transfer["description"], "transaction_id": transfer.get("id", ""),
                             "timestamp": transfer.get("timestamp", ""), "status": transfer.get("status", "PLANNED")})


def login_or_create(api, state, create):
    for user in state["users"]:
        status, record = api.call("POST", "/api/auth/login",
                                  {"username": user["username"], "password": user["password"]}, statuses=(200, 400))
        if status == 400:
            if not create:
                raise RuntimeError(f"Demo customer {user['username']} is not available for verification")
            _, record = api.call("POST", "/api/auth/register",
                                  {key: user[key] for key in ("username", "password", "email")})
        if record.get("username") != user["username"] or record.get("email") != user["email"] or record.get("role") != "USER":
            raise RuntimeError("Unexpected identity returned; no transfers will be made")
        if "password" in record:
            raise RuntimeError("The deployed API exposed a password hash; stop and check the deployed version")
        account = record.get("account") or {}
        if account.get("accountHolderName") != user["username"]:
            raise RuntimeError("Demo account ownership did not match")
        if user.get("account_id") and user["account_id"] != account["id"]:
            raise RuntimeError("Demo account ID changed; stop and inspect the seed state")
        user["id"], user["account_id"] = record["id"], account["id"]
        save(state)
        print(f"Customer ready: {user['username']} (account {account['id']})", flush=True)


def histories(api, state):
    return {user["account_id"]: api.call("GET", f"/api/transactions/account/{user['account_id']}", user=user)[1]
            for user in state["users"]}


def reconcile(state, history):
    existing = {record["description"]: record for records in history.values() for record in records
                if (record.get("description") or "").startswith(f"[agent-demo:{state['batch']}:")}
    for transfer in state["transfers"]:
        record = existing.get(transfer["description"])
        if not record:
            continue
        source = state["users"][transfer["source"]]["account_id"]
        target = state["users"][transfer["target"]]["account_id"]
        if (record["fromAccount"]["id"], record["toAccount"]["id"]) != (source, target):
            raise RuntimeError("Seed marker matched different accounts")
        if Decimal(str(record["amount"])).quantize(CENT) != Decimal(transfer["amount"]) or record["status"] != "COMPLETED":
            raise RuntimeError("Seed marker matched an unexpected amount or status")
        transfer.update(id=record["id"], timestamp=record["timestamp"], status=record["status"])
    pending = state.get("pending_transfer")
    if pending:
        if not state["transfers"][pending - 1].get("id"):
            raise RuntimeError(f"Transfer {pending} had an uncertain outcome. Inspect it before retrying; no automatic duplicate will be sent.")
        state["pending_transfer"] = None
    save(state)


def execute(api, state):
    login_or_create(api, state, create=True)
    reconcile(state, histories(api, state))
    for transfer in state["transfers"]:
        if transfer.get("id"):
            continue
        source = state["users"][transfer["source"]]
        target = state["users"][transfer["target"]]
        state["pending_transfer"] = transfer["index"]
        save(state)
        _, record = api.call("POST", "/api/transactions/transfer", {
            "fromAccountId": source["account_id"], "toAccountId": target["account_id"],
            "amount": float(Decimal(transfer["amount"])), "description": transfer["description"]}, user=source)
        if record.get("status") != "COMPLETED":
            raise RuntimeError("Transfer did not complete; inspect the saved pending operation")
        transfer.update(id=record["id"], timestamp=record["timestamp"], status=record["status"])
        state["pending_transfer"] = None
        save(state)
        if transfer["index"] % 10 == 0:
            print(f"Transfers completed: {transfer['index']}/50", flush=True)
    export_csv(state)


def verify(api, state):
    history = histories(api, state)
    reconcile(state, history)
    ids = {transfer.get("id") for transfer in state["transfers"]}
    if len(ids) != 50 or None in ids:
        raise RuntimeError("Expected exactly 50 distinct completed demo transfers")
    live_ids = {record["id"] for records in history.values() for record in records
                if (record.get("description") or "").startswith(f"[agent-demo:{state['batch']}:")}
    if live_ids != ids:
        raise RuntimeError("Live transaction IDs differ from the saved seed; inspect missing or duplicate records")
    report_users = []
    for user in state["users"]:
        _, account = api.call("GET", f"/api/accounts/{user['account_id']}", user=user)
        observed = Decimal(str(account["balance"])).quantize(CENT)
        if observed != Decimal(user["expected_balance"]):
            raise RuntimeError(f"Balance mismatch for {user['username']}; existing activity was not overwritten")
        _, notifications = api.call("GET", f"/api/notifications/recipient/{user['username']}", user=user)
        report_users.append({"username": user["username"], "account_id": user["account_id"], "balance": str(observed),
                             "transactions": len(history[user["account_id"]]), "notifications": len(notifications)})
    first, second = state["users"][:2]
    anonymous, _ = api.call("GET", f"/api/accounts/{first['account_id']}", statuses=(401,))
    denied, _ = api.call("GET", f"/api/accounts/{second['account_id']}", user=first, statuses=(403,))
    report = {"verified_at": datetime.now(timezone.utc).isoformat(), "base_url": state["base_url"],
              "customers": 5, "accounts": 5, "transactions": 50, "total_balance": "25000.00",
              "anonymous_account_status": anonymous, "cross_customer_status": denied, "users": report_users}
    REPORT_FILE.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    export_csv(state)
    print(json.dumps(report, indent=2), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default=BASE_URL)
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--execute", action="store_true", help="Create the planned synthetic records through the API")
    action.add_argument("--verify-only", action="store_true", help="Verify existing seed data without creating records")
    args = parser.parse_args()
    api = Api(args.base_url)
    if STATE_FILE.exists():
        state = json.loads(STATE_FILE.read_text(encoding="utf-8"))
        if state["base_url"] != api.base_url:
            raise RuntimeError("Saved seed belongs to another API; credentials will not be sent")
    else:
        if args.verify_only:
            raise RuntimeError("No saved demo seed to verify")
        state = make_plan(api.base_url)
        save(state)
    export_csv(state)
    if not args.execute and not args.verify_only:
        print("Plan prepared locally: 5 customers + 5 accounts + 50 transfers. No network writes.")
        print(f"Synthetic transfer preview: {CSV_FILE}")
        print(f"Private demo credentials and progress: {STATE_FILE}")
        print(json.dumps([{key: user[key] for key in ('username', 'expected_balance')} for user in state['users']], indent=2))
        return
    _, health = api.call("GET", "/api/health")
    if not isinstance(health, dict) or health.get("status") != "UP":
        raise RuntimeError("Backend health check did not report UP")
    if args.execute:
        execute(api, state)
    else:
        login_or_create(api, state, create=False)
    verify(api, state)


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(f"Seed stopped: {error}. Progress is preserved in {STATE_FILE}", file=sys.stderr)
        sys.exit(1)
