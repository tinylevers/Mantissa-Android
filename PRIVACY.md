# Privacy

Mantissa works out everything locally on your Android device. It has no server, no account, no advertising, and no analytics, and declares no network or sensitive permissions (`INTERNET`, location, camera, contacts, etc.).

## What is kept, and where

| What | Where | Why |
|---|---|---|
| The problems you have solved and their answers (the history), with the star, the note, and the list you gave them, and your lists | App-private internal storage on your device | So you can look at them again and find them |
| Your choices in Settings: angle unit, significant digits, keyboard mode, language, and how the history is grouped | App-private preferences (`SharedPreferences`) on your device | So the app opens the way you left it |

Nothing else is stored. Both are removed when you uninstall the app, and "Clear history" in the history screen removes unsaved problems (saved ones, and those in a list, stay until you unsave or delete them; a list stays until you delete it).

## Backup files and sharing

"Export…" in the history saves a copy of the history (the problems, their notes, and your lists) as a JSON file in the location you choose in Android's system file picker, and "Import…" reads a file you choose there. Mantissa sends neither anywhere. "Share" gives the text of a problem, or of the problems shown, to the app you pick in Android's system share sheet. A file you export is yours: it stays where you saved it even after you uninstall the app, and you remove it yourself.

## Withdrawing permissions and asking for deletion

Mantissa declares no network or sensitive permissions, so there is nothing to withdraw. The author holds no copy of anything you enter and runs no account, so there is nothing to ask the author to delete. Everything the app stores is removed when you uninstall the app; files you export are not part of it and stay where you saved them until you remove them.

## What is sent

Nothing. The app never opens a network connection, so there is nothing to send and nothing to receive.

## Questions

Questions about privacy: open an issue at https://github.com/tinylevers/Mantissa-Android/issues.
