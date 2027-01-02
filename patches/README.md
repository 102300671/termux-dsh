# DSH companion patches

`dsh-mobile-xc-android-chrome.diff` applies to `dsh-mobile-xc@0.6.19`
(MIT) and adds the mobile Web chrome used by Termux:Dsh: top filler
buttons, safe-area offset for the mobile app shell, and the element picker.

It is kept here for reference and reproducibility. The DSH profile that runs
inside Termux must have a matching patched `dsh-mobile-xc`; installing this
repository alone does not patch the DSH profile.

Other optional host plugins such as `@local/android-desktop` and
`@local/dsh-vscreen` live in the DSH profile, not in this APK.
