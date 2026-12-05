import inspect

import blivedm

print("BLiveClient.__init__:", inspect.signature(blivedm.BLiveClient.__init__))
print("client methods:", [m for m in dir(blivedm.BLiveClient) if not m.startswith("__")][:40])
print()
print("BaseHandler.__init__:", inspect.signature(blivedm.BaseHandler.__init__))
print("handler callbacks:", [m for m in dir(blivedm.BaseHandler) if m.startswith("_on_")])
print()
fields = getattr(blivedm.DanmakuMessage, "__dataclass_fields__", None)
print("DanmakuMessage fields:", list(fields.keys()) if fields else dir(blivedm.DanmakuMessage)[:20])
print()
print("client source head:")
source = inspect.getsource(blivedm.BLiveClient)
print("\n".join(source.splitlines()[:45]))
