# ArcPen Keyboard — Claude Instructions

## After every code change

Once a code change is complete, always ask the user two questions before finishing:

1. **Commit & push** — would they like you to commit the change and push it to GitHub (`origin/main`)?
2. **Deploy to device** — would they like you to build the APK and install it to the connected Android device?

Handle both actions yourself if confirmed. Do not perform either without explicit confirmation first.

### Build + install command

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$gradle = (Resolve-Path "$env:USERPROFILE\.gradle\wrapper\dists\gradle-8.6-bin\*\gradle-8.6\bin\gradle.bat")
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $gradle -p C:\work\arcpen-keyboard assembleDebug
& $adb install -r C:\work\arcpen-keyboard\app\build\outputs\apk\debug\app-debug.apk
```
