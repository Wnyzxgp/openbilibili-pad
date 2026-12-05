import inspect

import blivedm

for name in ("_init_host_server", "_parse_danmaku_server_conf", "_send_auth", "_on_ws_connect"):
    fn = getattr(blivedm.BLiveClient, name, None)
    if fn is None:
        print(name, "missing")
        continue
    print("=" * 20, name, "=" * 20)
    print(inspect.getsource(fn))
