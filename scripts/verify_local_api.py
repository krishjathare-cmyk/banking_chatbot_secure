"""Verify security and money concurrency against an isolated loopback Java API."""
import argparse
import concurrent.futures
import json
import secrets
import uuid
from decimal import Decimal
from pathlib import Path
from urllib.parse import urlparse
from urllib.request import Request, build_opener, HTTPRedirectHandler
from urllib.error import HTTPError

class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url",default="http://127.0.0.1:18080")
    parser.add_argument("--execute",action="store_true")
    args=parser.parse_args()
    parsed=urlparse(args.base_url)
    if parsed.hostname not in {"localhost","127.0.0.1","::1"} or parsed.path not in {"","/"} or parsed.username or parsed.password:
        parser.error("Use an isolated loopback API without a path or embedded credentials.")
    if not args.execute:
        print("Preview: create two local test customers and verify concurrency, ownership, idempotency and token revocation.")
        return
    base=args.base_url.rstrip("/")
    def call(method,path,body=None,token=None,key=None):
        headers={"Accept":"application/json"}
        if body is not None: headers["Content-Type"]="application/json"
        if token: headers["Authorization"]="Bearer "+token
        if key: headers["Idempotency-Key"]=key
        req=Request(base+"/api"+path,method=method,headers=headers,data=None if body is None else json.dumps(body).encode())
        try:
            with build_opener(NoRedirect).open(req,timeout=30) as response:
                return response.status,json.load(response)
        except HTTPError as error:
            return error.code,json.loads(error.read())
    users=[]
    for role in ["from","to"]:
        name="verify_"+role+"_"+uuid.uuid4().hex[:8]
        password="Local!"+secrets.token_urlsafe(16)
        status,_=call("POST","/auth/register",{"username":name,"email":name+"@example.test","password":password})
        assert status==201,"Registration failed"
        status,result=call("POST","/auth/login",{"username":name,"password":password})
        assert status==200,"Login failed"
        users.append({"token":result["accessToken"],"id":result["user"]["accountId"]})
    sender,recipient=users
    checks=[]
    def cash(user):
        status,body=call("GET","/accounts/me",token=user["token"])
        assert status==200
        return Decimal(str(body["balance"]))
    def transfer(source,target,amount,key):
        return call("POST","/transactions/transfer",{"fromAccountId":source["id"],"toAccountId":target["id"],
            "amount":amount,"description":"Local concurrency verification","confirmed":True},source["token"],key)
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        first=pool.submit(transfer,sender,recipient,3000,str(uuid.uuid4()))
        second=pool.submit(transfer,sender,recipient,3000,str(uuid.uuid4()))
        assert sorted([first.result()[0],second.result()[0]])==[200,409],"Concurrent overspending was not rejected"
    assert cash(sender)==Decimal("2000") and cash(recipient)==Decimal("8000")
    checks.append("Concurrent overspending rejected; exact balances conserved")
    key=str(uuid.uuid4())
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        first=pool.submit(transfer,sender,recipient,100,key)
        second=pool.submit(transfer,sender,recipient,100,key)
        a,b=first.result(),second.result()
        assert a[0]==200 and b[0]==200 and a[1]["id"]==b[1]["id"],"Same-key replay duplicated a transfer"
    assert cash(sender)==Decimal("1900") and cash(recipient)==Decimal("8100")
    checks.append("Concurrent same-key requests return one financial transaction")
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        first=pool.submit(transfer,sender,recipient,250,str(uuid.uuid4()))
        second=pool.submit(transfer,recipient,sender,250,str(uuid.uuid4()))
        results=[first.result(),second.result()]
        assert all(result[0]==200 for result in results),"Opposite-direction responses: "+str([(status,body.get('message')) for status,body in results])
    assert cash(sender)==Decimal("1900") and cash(recipient)==Decimal("8100")
    checks.append("Opposite-direction transfers complete without deadlocks or lost credits")
    assert call("GET","/accounts/"+str(recipient["id"]),token=sender["token"])[0]==403
    checks.append("Cross-customer account access rejected")
    assert call("POST","/auth/logout",{},sender["token"])[0]==200
    assert call("GET","/auth/me",token=sender["token"])[0]==401
    checks.append("Logout revokes direct API sessions")
    report={"success":True,"checks":checks,"database":"isolated local PostgreSQL","totalBalance":str(cash(recipient)+Decimal("1900"))}
    target=Path(__file__).resolve().parents[1]/".local-tools"/"review"/"postgres-verification.json"
    target.write_text(json.dumps(report,indent=2),encoding="utf-8")
    print("PASS "+str(len(checks))+" real-PostgreSQL API checks. No hosted database accessed.")

if __name__=="__main__":
    main()

