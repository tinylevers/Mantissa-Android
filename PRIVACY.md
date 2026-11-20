# Privacy

Mantissa performs all calculations locally on your Android device. It has no server, no account, no advertising, and no analytics, and declares no network or sensitive permissions (`INTERNET`, location, camera, contacts, etc.).

## What is stored locally

| What | Where | Why |
|---|---|---|
| Calculation history and saved items | App-private internal storage | So you can revisit past problems |
| Settings (angle unit, significant digits, keyboard mode, in-app language) | App-private preferences (`DataStore` / `SharedPreferences`) | So the app restores your choices |

Uninstalling the app removes all stored data.

## What is transmitted

Nothing. The app never opens a network connection.

## Questions

Open an issue in the repository.
