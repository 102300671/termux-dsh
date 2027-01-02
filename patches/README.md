# DSH companion patches

`dsh-mobile-xc-android-chrome.diff` applies to `dsh-mobile-xc@0.6.19`
(MIT) and adds the mobile Web chrome used by Termux:Dsh: top filler
buttons, safe-area offset for the mobile app shell, and the element picker.

It is kept here for reference and reproducibility. The DSH profile that runs
inside Termux must have a matching patched `dsh-mobile-xc`; installing this
repository alone does not patch the DSH profile.

Other optional host plugins such as `@local/android-desktop` and
`@local/dsh-vscreen` live in the DSH profile, not in this APK.

## Commands add-section patch

`dsh-commands-add-media.py` adds the `camera` / `album` client commands to the
"添加" group in the `/` command menu instead of the "指令" group. Run it against
`@deepseek-ai/dsh/node_modules/@deepseek-ai/dsh-client-ui-commands/lib/client.js`.
It is required only for the menu ordering; the commands themselves are
registered by `dsh-mobile-xc`'s Android chrome patch.
