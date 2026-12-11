# Aamar SIP Test

Standalone Android SIP test app. This repository is separate from Aamar-App.

## Before testing
- The only confirmed value from the office softphone settings is outbound proxy `103.101.197.95`.
- Registrar/SIP domain and SIP port still need confirmation from the SIP provider. The app initially suggests `103.101.197.95` and UDP port `5060` as test values, not verified settings.
- Enter SIP credentials on the device only. Never commit credentials or send the password in chat.
- This first build is a foreground test. Keep the app open while testing incoming calls; background/push calling is not implemented.

## Build
GitHub Actions builds a debug APK on push to `main` or when manually started. Download the `aamar-sip-test-debug` artifact from the workflow run.
