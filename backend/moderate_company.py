import argparse
import json
from .companies import moderate
from .db import initialize

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Review a company submission")
    parser.add_argument("id", type=int)
    parser.add_argument("decision", choices=["approved", "rejected"])
    parser.add_argument("--reason", default="")
    args = parser.parse_args()
    initialize()
    try:
        print(json.dumps(moderate(args.id, args.decision, args.reason), ensure_ascii=False))
    except ValueError as exc:
        parser.error(str(exc))
