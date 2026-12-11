# Aamar SIP Test

Standalone Android SIP test app. This repository is separate from Aamar-App.

## Before testing
- Enter the SIP server, registrar, and outbound proxy supplied by your SIP provider. These are separate settings and must not be guessed.
- Registrar/SIP domain and SIP port must be confirmed by the SIP provider before registration testing.
- Enter SIP credentials on the device only. Never commit credentials or send the password in chat.
- This first build is a foreground test. Keep the app open while testing incoming calls; background/push calling is not implemented.

## Build
GitHub Actions builds a debug APK on push to `main` or when manually started. Download the `aamar-sip-test-debug` artifact from the workflow run.
