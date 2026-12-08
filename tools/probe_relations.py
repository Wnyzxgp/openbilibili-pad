import sys

sys.path.insert(0, "tools")
from bili import get


def main():
    vmid = int(sys.argv[1]) if len(sys.argv) > 1 else 97243353
    page = get(
        f"https://api.bilibili.com/x/relation/followings?vmid={vmid}&pn=1&ps=10"
    )
    code = page.get("code")
    print("followings code", code)
    if code != 0:
        return
    users = page["data"]["list"]
    mids = [u["mid"] for u in users]
    print("sample", [(m, users[i].get("attribute"), users[i].get("tag"), users[i].get("uname")) for i, m in enumerate(mids[:3])])
    rel = get("https://api.bilibili.com/x/relation/relations?fids=" + ",".join(map(str, mids)))
    print("relations code", rel.get("code"), "type", type(rel.get("data")).__name__)
    data = rel.get("data") or {}
    if isinstance(data, dict):
        print("keys sample", list(data.keys())[:3])
        m = mids[0]
        print("viewer", (data.get(str(m)) or data.get(m)))
    for m in mids[:5]:
        val = data.get(str(m)) if isinstance(data, dict) else None
        print(m, "list.attribute=", next((u.get("attribute") for u in users if u["mid"] == m), None), "viewer=", (val or {}).get("attribute") if isinstance(val, dict) else val)


if __name__ == "__main__":
    main()
