"""Company submissions: independent of the catalog until operator approval."""
import json
from .catalog import DATA, PLACES
from .db import transaction

CATEGORIES = {
    c["id"]: (v, c)
    for v in DATA["config"]["verticals"] if v.get("enabled", True)
    for c in v["categories"]
}
PUBLIC_ID_BASE = 1_000_000


def ref(item):
    return {key: item[key] for key in ("id", "slug", "name", "color", "icon") if key in item}


def public_place(row, payload):
    """Expose public business information only; moderation contact never enters the catalog."""
    vertical, category = CATEGORIES[payload["category_id"]]
    return {
        "id": PUBLIC_ID_BASE + row["id"], "slug": f"company-{row['id']}",
        "name": payload["name"], "short": payload["description"][:220],
        "description": payload["description"], "address": payload["address"], "city": payload["city"],
        "lat": payload["lat"], "lng": payload["lng"], "website": payload.get("website", ""),
        "phone": "", "email": "", "photos": [], "status": "open", "rating": 0.0, "reviews_count": 0,
        "price_level": 1, "tags": [], "labels": [], "formats": [], "made_in_region": False,
        "accessible": False, "hours": {}, "views": 0, "favorites_count": 0,
        "vertical": ref(vertical), "category": ref(category), "moderation": "published",
        "services": [], "portfolio": [], "attrs": {}, "fields": [],
    }


def all_places(db=None):
    if db is None:
        with transaction() as conn:
            return all_places(conn)
    out = dict(PLACES)
    for row in db.execute("SELECT id, payload FROM submissions WHERE kind='company' ORDER BY id"):
        payload = json.loads(row["payload"])
        if payload.get("status") != "approved":
            continue
        if payload["category_id"] not in CATEGORIES:
            continue
        place = public_place(row, payload)
        if place["id"] not in out:
            out[place["id"]] = place
    return out


def moderate(identifier, decision, reason=""):
    """Operator-only operation from the server shell, no unauthenticated admin endpoint."""
    if decision not in ("approved", "rejected"):
        raise ValueError("Invalid decision")
    with transaction(write=True) as db:
        row = db.execute("SELECT id, payload FROM submissions WHERE kind='company' AND id=?", (identifier,)).fetchone()
        if row is None:
            raise ValueError("Company submission not found")
        payload = json.loads(row["payload"])
        if payload.get("status") != "pending":
            raise ValueError("Submission already reviewed")
        if decision == "approved" and (payload["category_id"] not in CATEGORIES or PUBLIC_ID_BASE + identifier in PLACES):
            raise ValueError("Category unavailable or identifier collision")
        payload.update(status=decision, moderation_note=reason[:1000])
        db.execute("UPDATE submissions SET payload=? WHERE id=?", (json.dumps(payload, ensure_ascii=False), identifier))
    return {"id": identifier, "status": decision}
