import os
import tempfile
import unittest
import uuid
from fastapi.testclient import TestClient
from backend.main import app
from backend.companies import moderate, PUBLIC_ID_BASE
from backend.db import transaction


class CompanyTest(unittest.TestCase):
    def test_guest_and_account_moderation(self):
        with tempfile.TemporaryDirectory() as directory:
            old = os.environ.get("MOBILE_DB")
            os.environ["MOBILE_DB"] = directory + "/data.sqlite3"
            try:
                with TestClient(app) as c:
                    path = "/api/companies/submissions"
                    initial = len(c.get("/api/sync/bundle").json()["places"])
                    body = {"name":"Тестовая мастерская","category_id":17,"city":"Донецк","address":"Тестовый адрес",
                            "description":"Описание тестового предприятия","contact":"operator@example.org",
                            "website":"https://example.org","lat":48.008,"lng":37.804,"consent":True}
                    key = {"Idempotency-Key":str(uuid.uuid4())}
                    r = c.post(path, json=body, headers=key)
                    self.assertEqual(r.status_code, 201, r.text)
                    guest_id = r.json()["id"]
                    self.assertEqual(r.json()["status"],"pending")
                    self.assertEqual(c.post(path, json=body, headers=key).json(),r.json())
                    self.assertEqual(c.post(path, json={**body,"consent":False}).status_code,422)
                    self.assertEqual(c.post(path, json={**body,"lat":99}).status_code,422)
                    self.assertEqual(c.post(path, json={**body,"contact":"bad"}).status_code,422)
                    self.assertEqual(c.post(path, json=body, headers={"Authorization":"Bearer invalid"}).status_code,401)
                    self.assertEqual(len(c.get("/api/sync/bundle").json()["places"]), initial)
                    auth = c.post("/api/auth/register",json={"email":"owner@example.org","name":"Владелец","password":"test-passphrase"})
                    self.assertEqual(auth.status_code,201,auth.text)
                    headers = {"Authorization":"Bearer "+auth.json()["token"]}
                    r = c.post(path,json={**body,"name":"Компания из аккаунта"},headers=headers)
                    self.assertEqual(r.status_code,201,r.text)
                    owner_id = r.json()["id"]
                    self.assertEqual(c.get("/api/me/companies").status_code,401)
                    history = c.get("/api/me/companies",headers=headers).json()
                    self.assertEqual([x["id"] for x in history],[owner_id])
                    self.assertEqual(history[0]["status"],"pending")
                    with transaction() as db:
                        guest = db.execute("SELECT user_id FROM submissions WHERE id=?",(guest_id,)).fetchone()
                        owner = db.execute("SELECT user_id FROM submissions WHERE id=?",(owner_id,)).fetchone()
                        self.assertIsNone(guest["user_id"])
                        self.assertIsNotNone(owner["user_id"])
                    moderate(guest_id,"approved")
                    moderate(owner_id,"rejected","Уточнить адрес")
                    published = c.get("/api/sync/bundle").json()["places"]
                    self.assertEqual(len(published),initial+1)
                    company = next(x for x in published if x["id"]==PUBLIC_ID_BASE+guest_id)
                    self.assertNotIn("contact",company)
                    self.assertNotIn("operator@example.org",str(company))
                    self.assertEqual(company["lat"],48.008)
                    self.assertEqual(c.get(f"/api/places/{company['id']}").status_code,200)
                    self.assertEqual(c.get(f"/place/{company['slug']}").status_code,200)
                    self.assertEqual(c.post("/api/me/favorites/sync",headers=headers,json={"ids":[company["id"]]}).json()["ids"],[company["id"]])
                    self.assertEqual(c.get("/api/me/companies",headers=headers).json()[0]["status"],"rejected")
                    self.assertEqual(c.get("/api/places/"+str(PUBLIC_ID_BASE+owner_id)).status_code,404)
                    with self.assertRaises(ValueError): moderate(guest_id,"approved")
            finally:
                if old is None: os.environ.pop("MOBILE_DB",None)
                else: os.environ["MOBILE_DB"]=old

if __name__ == "__main__":
    unittest.main()
