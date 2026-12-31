# Third-party notices

Termux:Dsh itself is licensed under GPL-3.0-only (`LICENSE`). The following
components are used or referenced by the project and retain their own licenses.

## DeepSeek Harness (`@deepseek-ai/dsh`)

- Project: https://github.com/deepseek-ai/deepseek-harness
- License: MIT
- Copyright: Copyright (c) 2026 DeepSeek
- Full text: `LICENSES/MIT-dsh.txt`
- Usage: Termux:Dsh launches an already-installed DSH Web backend and talks to
  its local HTTP endpoint. DSH source is not bundled in this repository.

## dsh-mobile-xc

- Project: https://github.com/xchannel1987/dsh-mobile-xc
- Version patched here: 0.6.19
- License: MIT
- Copyright: xchannel1987
- Full text: `LICENSES/MIT-dsh-mobile-xc.txt`
- Usage: The patch in `patches/dsh-mobile-xc-android-chrome.diff` adds the
  mobile Web chrome (top buttons and safe-area offset) to the DSH client.

## WebViewUpgrade

- Project: https://github.com/JonaNorman/WebViewUpgrade
- License: Apache License 2.0
- Full text: `LICENSES/Apache-2.0.txt`
- Usage: `libs/webviewup.jar` provides WebView/Chrome provider selection and the
  sandboxed process stub used by the app.

## vscreen

- License: LGPL-3.0
- `assets/vscreen.jar` contains code derived from android-vscreen / Operit and
  the DSH Android vscreen plugin implementation.
- Corresponding source: `assets/vscreen-src/`
- Full license text: `assets/LGPL-3.0.txt`
- Source/attribution notice: `assets/VSREEN_NOTICE.txt`

## Termux

- Project: https://github.com/termux/termux-app
- Termux is not bundled in this repository. The app is an additional,
  unofficial plugin that shares `sharedUserId=com.termux` and therefore must
  be signed with the same key as the Termux app/plug-ins on the device.
- Termux names and marks belong to their respective owners. This project is not
  affiliated with or endorsed by the Termux maintainers.
