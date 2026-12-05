import inspect

import blivedm

for method in ("start", "init_room", "join", "stop", "stop_and_close", "close"):
    fn = getattr(blivedm.BLiveClient, method, None)
    if fn is None:
        print(method, "missing")
        continue
    print(method, inspect.signature(fn), "| coroutine:", inspect.iscoroutinefunction(fn))

print()
print(inspect.getsource(blivedm.BLiveClient.start))
print(inspect.getsource(blivedm.BLiveClient.init_room))
