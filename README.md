# Cap

Cap is a personal Android app for practising spoken French at work, 30 minutes a day, for an Arabic-speaking engineer. The interface is in Arabic and the French appears as the content to learn. It is plain Kotlin with no external libraries, built for a single user.

## Build

GitHub Actions runs the unit tests and builds the APK on every push. A push to `main` also publishes the APK under Releases. There is no local setup.

## Keys

API keys are entered in the app and stay only on the phone. None are stored in this repository. `app/cap.jks` is the app's personal signing key, kept here so each build installs over the previous one.
