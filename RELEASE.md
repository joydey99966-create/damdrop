# Signing & release build

The keystore and its passwords are **never committed**. This repo's `local.properties`
is git-ignored and holds them locally.

## One-time keystore creation (already done on this machine)

```bat
"%JAVA_HOME%\bin\keytool.exe" -genkeypair -v ^
  -keystore C:\Users\joyde\AppData\Local\Temp\opencode\damdrop-release.jks ^
  -alias damdrop -keyalg RSA -keysize 2048 -validity 10000 ^
  -storepass <STORE_PASSWORD> -keypass <KEY_PASSWORD> ^
  -dname "CN=DamDrop, OU=Personal, O=DamDrop, L=Unknown, ST=Unknown, C=BD"
```

Keep the `.jks` outside the repo (or in a git-ignored location). Back it up safely:
losing it means you cannot sign future updates with the same identity.

## `local.properties` (git-ignored)

```properties
sdk.dir=C\:\\Users\\joyde\\AppData\\Local\\Android\\Sdk
keyStoreFile=C\:\\Users\\joyde\\AppData\\Local\\Temp\\opencode\\damdrop-release.jks
keyStorePassword=<STORE_PASSWORD>
keyAlias=damdrop
keyPassword=<KEY_PASSWORD>
```

`app/build.gradle.kts` reads these into a `release` `signingConfig`. If the keystore
properties are absent, the release build falls back to unsigned (do not ship that).

## Build & verify

```bat
set ANDROID_HOME=C:\Users\joyde\AppData\Local\Android\Sdk
set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr
gradlew.bat assembleRelease
adb install -r app\build\outputs\apk\release\app-release.apk
```

Verify signature (v2 scheme is expected here):

```bat
%ANDROID_HOME%\build-tools\36.0.0\apksigner.bat verify --verbose app\build\outputs\apk\release\app-release.apk
```

**Output:** `app\build\outputs\apk\release\app-release.apk`
