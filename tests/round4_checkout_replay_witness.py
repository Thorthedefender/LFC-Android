"""Exact current Reg TEST checkout retries and receipt through portable Android review.

No real payment, no new checkout on the server. Synthetic owning rows represent
an earlier committed checkout whose response was lost.
"""
import json,subprocess,sys
from pathlib import Path
from tempfile import TemporaryDirectory
REG_TREE="5f747e2005b13a1f49f94c37ad073dbe30454c86"
START="2027-01-01T00:00:00.000Z"
END="2027-12-01T00:00:00.000Z"
NOW=1800000000

def main(reg,foundation,classes):
    assert subprocess.check_output(["git","-C",str(reg),"rev-parse","HEAD^{tree}"],text=True).strip()==REG_TREE
    assert not subprocess.check_output(["git","-C",str(reg),"status","--porcelain"],text=True)
    assert (reg/"src/reg_system/webapi/android-registration-v1.json").read_bytes()==(Path(__file__).resolve().parents[1]/"config/reg-android-registration-v1.json").read_bytes()
    sys.path.insert(0,str(reg/"src"))
    from reg_system.bootstrap import verified_foundation
    with verified_foundation(foundation),TemporaryDirectory() as tmp:
        from lfc_foundation.config import Config
        from lfc_foundation.data import LocalStore,StoreConfig
        from lfc_foundation.identity import TrustPolicy,SyntheticAuthority
        from lfc_foundation.values import new_id
        from reg_system.domain import migrate,EventScope
        from reg_system.identity import AttendeeAuthority
        from reg_system.identity.session import ANDROID_CLIENT,ANDROID_AUDIENCE
        from reg_system.orders import Orders
        from reg_system.portal.domain import Portal
        root=Path(tmp)
        with LocalStore(StoreConfig(root/"reg","LFC-Reg-System","test")) as store:
            migrate(store)
            trust=TrustPolicy("https://attendee.synthetic.invalid",ANDROID_AUDIENCE,"attendee")
            issuer=SyntheticAuthority(Config(profile="test"),trust,clock=lambda:NOW)
            class Introspector:
                def inspect(self,token):
                    claims=issuer.inspect(token);claims["lfc_account_verified"]=True;return claims
            auth=AttendeeAuthority(store,trust,Introspector(),clock=lambda:NOW)
            token=issuer.issue(new_id(),"reg.attendee.read-self reg.order.read-self").access
            actor=auth.onboard(token);session=auth.open_session(token,ANDROID_CLIENT)
            scope=EventScope(new_id(),new_id());pool,tier=new_id(),new_id()
            orders=Orders(store,auth,None,clock=lambda:NOW);portal=Portal(auth,clock=lambda:NOW)
            with store.transaction() as db:
                db.execute("INSERT INTO event_refs VALUES(?,?,?,?,?,?,?,?,?)",(scope.event_id,scope.org_id,"Synthetic event",START,END,"published",1,"1.0.0",START))
                db.execute("INSERT INTO fee_policies VALUES(?,?,?,?,?)",(scope.org_id,scope.event_id,1,0,0))
                db.execute("INSERT INTO ticket_pools VALUES(?,?,?,?,?)",(pool,scope.org_id,scope.event_id,"Synthetic pool",20))
                db.execute("INSERT INTO ticket_tiers VALUES(?,?,?,?,?,?,?,?,?)",(tier,scope.org_id,scope.event_id,pool,"Synthetic ticket",1000,START,END,"verified-attendee"))
            for state,stored,total,expires,pay,captured in (
                ("pending","pending",1000,END,None,0),
                ("expired","pending",1000,START,None,0),
                ("cancelled","cancelled",1000,END,None,0),
                ("confirmed","confirmed",0,END,None,0),
                ("confirmed","confirmed",1000,END,"captured",1000)):
                order,cart,hold=new_id(),new_id(),new_id()
                with store.transaction() as db:
                    db.execute("INSERT INTO ticket_holds VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        (hold,scope.org_id,scope.event_id,actor,tier,pool,1,None,None,total,0,total,END,"held"))
                    db.execute("INSERT INTO carts VALUES(?,?,?,?,?)",(cart,scope.org_id,scope.event_id,actor,"checked-out"))
                    db.execute("INSERT INTO reg_orders VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        (order,cart,scope.org_id,scope.event_id,actor,total,0,0,0,total,1,expires,stored,START))
                    db.execute("INSERT INTO order_lines VALUES(?,?,?,?,?,?,?,?,?)",(order,hold,tier,pool,1,None,total,0,total))
                    if pay:db.execute("INSERT INTO payment_intents VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                        (new_id(),scope.org_id,scope.event_id,order,actor,total,captured,0,1,pay,new_id()))
                args=(session.secret,token,session.client,scope);before=store.connection.total_changes
                checkout=orders.checkout(*args,cart,order);receipt=portal.order_view(*args,order)
                assert store.connection.total_changes==before
                assert checkout["state"]==receipt["status"]==state
                fixture=root/"fixture.json";fixture.write_text(json.dumps({"checkout":checkout,"receipt":receipt}))
                r=subprocess.run(["java","-cp",str(classes),"lfc.android.api.Round4CheckoutReplayTest",str(fixture),state],
                                 capture_output=True,text=True,timeout=10,check=True)
                assert "PASS actual owning checkout replay" in r.stdout
                print(r.stdout,end="")
if __name__=="__main__":main(*(Path(p).resolve(strict=True) for p in sys.argv[1:]))
