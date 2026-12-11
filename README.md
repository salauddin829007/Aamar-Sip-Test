# Aamar SIP Test

Standalone Android SIP test app. This repository is separate from Aamar-App.

## Before testing
- Enter the SIP server, registrar, and outbound proxy supplied by your SIP provider. These are separate settings and must not be guessed.
- Registrar/SIP domain and SIP port must be confirmed by the SIP provider before registration testing.
- Enter SIP credentials on the device only. Never commit credentials or send the password in chat.
- This first build is a foreground test. Keep the app open while testing incoming calls; background/push calling is not implemented.

## Login
- Enter your own SIP Username, Password, Server and Port on the login screen. Nothing is hardcoded in the source.
- The password is never stored. Username, server and port are saved on the phone only if "Remember" is ticked.
- Login succeeds only after the SIP server accepts the registration; there is no demo or fake login.

## Build
GitHub Actions builds a debug APK on push to `main` or when manually started. Download the `aamar-sip-test-abi-apks` artifact from the workflow run.
