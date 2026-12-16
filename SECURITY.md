# Security policy

## Supported versions

Only the latest release on [GitHub Releases](https://github.com/creepyzzzz/Finnish/releases/latest) gets fixes.
The app updates itself from there, so please check the issue on the newest version first.

## Reporting a vulnerability

Please **do not open a public issue** for a security problem.

Report it privately through GitHub's private vulnerability reporting:

1. Open the [Security tab](https://github.com/creepyzzzz/Finnish/security) of this repository.
2. Choose **Report a vulnerability**.
3. Describe what you found, the app version, your device and Android version, and the steps to reproduce it.

You should get a first reply within a week. Once a fix is released, you are welcome to be credited in the
changelog if you want to be.

## Scope

Finnish keeps all data on the device (Room database and DataStore). It needs the internet only to check
GitHub Releases for updates and to download the update APK, which is installed only when its package name and
signing certificate match the installed app. Reports about the updater, reminders, the home-screen widget or
anything that could leak or corrupt local data are especially welcome.
