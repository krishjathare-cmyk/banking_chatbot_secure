"""Populate an isolated LOCAL bank through its real APIs. Never connects to Neon or a hosted bank."""
import argparse
import json
import secrets
import uuid
from pathlib import Path
from urllib.parse import urlparse
from urllib.request import Request, build_opener, HTTPRedirectHandler
from urllib.error import HTTPError

ROOT = Path(__file__).resolve().parents[1]
class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://127.0.0.1:18080")
    parser.add_argument("--execute", action="store_true")
    parser.add_argument("--manifest", type=Path, default=ROOT / ".local-tools" / "review" / "local-demo-accounts.json")
    args = parser.parse_args()
    parsed = urlparse(args.base_url)
    if parsed.hostname not in {"localhost", "127.0.0.1", "::1"} or parsed.scheme not in {"http", "https"} or parsed.path not in {"", "/"} or parsed.username or parsed.password:
        parser.error("Use a loopback URL for an isolated local bank, without credentials or a path.")
    if not args.execute:
        print("Preview: create six local customers, debit/credit cards, sixty transfers, loans, savings and support requests. Add --execute to populate the local bank.")
        return
    base = args.base_url.rstrip("/")
    manifest_path = args.manifest.resolve()
    if not manifest_path.is_relative_to((ROOT / ".local-tools").resolve()):
        parser.error("Keep generated credentials inside the ignored .local-tools directory.")
    folder = manifest_path.parent
    folder.mkdir(parents=True, exist_ok=True)
    if manifest_path.exists():
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
        if manifest["baseUrl"] != base:
            parser.error("The saved local manifest belongs to another bank URL. Preserve it and use a separate local workspace.")
    else:
        manifest = {"baseUrl": base, "runId": uuid.uuid4().hex[:12], "customers": [
            {"username": name, "password": "Local!" + secrets.token_urlsafe(18)}
            for name in ["alex.morgan", "maya.shah", "sam.rivera", "nina.patel", "omar.khan", "emma.wilson"]
        ]}
    def save():
        manifest_path.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    save()
    opener = build_opener(NoRedirect)
    tokens = {}
    def api(method, path, body=None, user=None, key=None, accept=(200,201)):
        headers = {"Accept": "application/json"}
        if body is not None:
            headers["Content-Type"] = "application/json"
        if user:
            headers["Authorization"] = "Bearer " + tokens[user["username"]]
        if key:
            headers["Idempotency-Key"] = "local-" + manifest["runId"] + "-" + key
        request = Request(base + "/api" + path, data=None if body is None else json.dumps(body).encode(), headers=headers, method=method)
        try:
            with opener.open(request, timeout=45) as response:
                status = response.status
                result = json.load(response)
        except HTTPError as error:
            status = error.code
            result = json.loads(error.read().decode())
        if status not in accept:
            raise RuntimeError(f"{method} {path} failed with HTTP {status}: {result.get('message', 'Request failed')}")
        return result
    for user in manifest["customers"]:
        if not user.get("accountId"):
            api("POST", "/auth/register", {"username": user["username"], "email": user["username"] + "@example.test", "password": user["password"]}, accept=(201,409))
        login = api("POST", "/auth/login", {"username": user["username"], "password": user["password"]})
        if "accessToken" not in login:
            raise RuntimeError("Use the direct Java API port, not the browser gateway port.")
        tokens[user["username"]] = login["accessToken"]
        user["accountId"] = login["user"]["accountId"]
        save()
    references = ["Shared groceries", "Weekend getaway", "Utilities split", "Concert tickets", "Dinner with friends",
                  "Apartment supplies", "Rent contribution", "Coffee catch-up", "Bookshop finds", "Transit pass"]
    for index, user in enumerate(manifest["customers"]):
        api("POST", "/demo/portfolio", {"confirmed": True}, user, f"portfolio-{index}")
        cards = api("GET", "/cards", user=user)
        debit = next(card for card in cards if card["type"] == "DEBIT")
        credit = next(card for card in cards if card["type"] == "CREDIT")
        api("POST", "/cards/" + debit["id"] + "/simulate-purchase", {"merchant":"Demo · Green Market","amount":76.20 + index,"confirmed":True}, user, f"debit-{index}")
        api("POST", "/cards/" + credit["id"] + "/payments", {"amount":45.50,"confirmed":True}, user, f"card-pay-{index}")
        loan = api("POST", "/loans", {"productCode":"PERSONAL_FLEX","amount":3000 if index != 3 else 10000,"months":12,
                                     "monthlyIncome":4000 if index != 3 else 200,"purpose":"Fictional home improvements","confirmed":True}, user, f"loan-{index}")
        if index != 1:
            api("POST", "/loans/" + loan["id"] + "/simulate-review", {"confirmed":True}, user, f"loan-review-{index}")
        deposit = api("POST", "/deposits", {"productCode":"TERM_6" if index % 2 == 0 else "TERM_12","amount":1000 if index == 0 else 500,"confirmed":True}, user, f"savings-{index}")
        if index == 5:
            api("POST", "/deposits/" + deposit["id"] + "/close", {"confirmed":True}, user, f"savings-close-{index}")
        api("POST", "/support/tickets", {"category":"CARD","subject":"Understanding my daily card limit","message":"This is a fictional support request about the simulated daily card limit."}, user, f"support-{index}")
    for n in range(60):
        sender = manifest["customers"][n % 6]
        recipient = manifest["customers"][(n + 1) % 6]
        api("POST", "/transactions/transfer", {"fromAccountId":sender["accountId"],"toAccountId":recipient["accountId"],
            "amount":20 + (n * 7 % 90) + (n % 4) * .25,"description":"[local-demo:" + manifest["runId"] + "] " + references[n % len(references)],"confirmed":True},
            sender, f"transfer-{n}")
    manifest["complete"] = True
    for user in manifest["customers"]:
        account = api("GET", "/accounts/me", user=user)
        user["balance"] = account["balance"]
    save()
    print("Populated six LOCAL customers, sixty peer transfers and sample banking products.")
    print("Private local sign-in details: " + str(manifest_path))
    print("No hosted bank or Neon database was accessed.")

if __name__ == "__main__":
    main()

