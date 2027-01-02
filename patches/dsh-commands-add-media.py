#!/usr/bin/env python3
"""Put the client camera/album commands in the / menu's 添加 group.

Usage: python3 dsh-commands-add-media.py [path-to-dsh-client-ui-commands/lib/client.js]

Default path is the npm-installed DSH 0.4 package. Re-run after upgrading DSH.
"""
import sys
from pathlib import Path

p = Path(sys.argv[1] if len(sys.argv) > 1 else
         "/root/.nvm/versions/node/v26.13.1/lib/node_modules/@deepseek-ai/dsh/"
         "node_modules/@deepseek-ai/dsh-client-ui-commands/lib/client.js")
old = "SECTION_ROWS={add:[`file`,`goal`,`plan`,`feedback`],commands:[`compact`,`permission`,`model`,`export`]}"
new = "SECTION_ROWS={add:[`file`,`camera`,`album`,`goal`,`plan`,`feedback`],commands:[`compact`,`permission`,`model`,`export`]}"
s = p.read_text()
if new in s:
    print("already patched:", p)
elif old in s:
    p.write_text(s.replace(old, new, 1))
    print("patched:", p)
else:
    raise SystemExit("SECTION_ROWS pattern not found in " + str(p))
