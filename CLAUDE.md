# ArcPen Keyboard — Claude Instructions

## After every code change

Once a code change is complete, always ask the user two questions before finishing:

1. **Commit & push** — would they like you to commit the change and push it to GitHub (`origin/main`)?
2. **Deploy to device** — would they like you to build the APK and install it to the connected Android device?

Handle both actions yourself if confirmed. Do not perform either without explicit confirmation first.

### Build + install command

On the Windows PC, where the JDK, Android SDK and Gradle cache live in `D:\dev-tools`:

```powershell
. D:\dev-tools\env.ps1
Set-Location D:\work\arcpen-keyboard
.\gradlew.bat assembleDebug
if ($?) { adb install -r app\build\outputs\apk\debug\app-debug.apk }
```

- `gradlew.bat` and `local.properties` are git-ignored, so a fresh clone has neither. Create the first by running `gradle wrapper` with any Gradle 8.6. The second needs one line: `sdk.dir=D\:/dev-tools/android-sdk`.
- The APK is signed with this PC's debug key. An install signed on another machine has to be uninstalled first, and ArcPen then has to be enabled and selected again.
