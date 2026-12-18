# StepUnlock (prototype)
Open in Android Studio, let Gradle sync, run on a real device. Jetpack Compose UI, no accessibility service.
Open the Setup tab and finish the 5 steps. Edit what is blocked in the Blocklist tab
(adding is instant; removing applies the next day). Defaults: X, Instagram, TikTok, Facebook, Reddit, YouTube.
Rates are in Config.kt. Auto-start VPN after reboot: Settings > Network > VPN > StepUnlock > Always-on VPN
(leave "Block connections without VPN" off).

## Rules
100 steps = 1 minute, stored up to 60 minutes (no daily earning cap; balance resets at midnight).
Blocked apps and sites are locked unless you press Start. The timer counts down only while the screen is on,
stops when you press Stop or reach 0.
