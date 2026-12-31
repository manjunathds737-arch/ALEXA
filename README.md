# ALEXA Hands-free 1.1

Android source project. Build instructions below. No APK is bundled. The browser alone cannot run the voice service.

## Start on your phone after installation

1. Ensure an offline English text-to-speech voice is installed and media volume is audible. Open ALEXA while unlocked. In Settings choose Start listening, read the notice and allow microphone and notifications. The first run copies the offline model to internal storage.
2. Wait for the “Listening for Alexa” notification. Say “Alexa” or “Hey Alexa” as a separate phrase. Pause for “Yes Manju, how can I help?” then give one English command. If the model hears the name differently, try “Hey Alex”. A recognition session times out after about 14 seconds including the greeting.
3. Try “What time is it?”, “What is the date?”, “Volume up”, “Volume down”, “Cancel” or “Stop listening”. Volume changes one media step. These commands work without a cloud key. Turn the screen off and repeat. Anyone within range can use these commands. This is speech recognition, not speaker identification or voice enrollment.
4. Other commands such as “Open WhatsApp” are staged for review. Unlock and tap the notification within one minute. Check the text and tap Send. A new pending request replaces the last one. The assistant cannot unlock your phone. No calls are placed automatically. Online AI still requires approval.
5. Tap Stop in the notification or in Settings to end continuous listening. Restart manually after a reboot, force-stop or if Android closes it. The device must be powered on. Calls, other microphone apps, restrictions on background activity and battery management can interrupt listening. Disable hands-free before using tap-to-speak.

## What the microphone does

An Android foreground service uses a partial wake lock and runs local Vosk speech recognition continuously, which can significantly increase battery use. Audio is processed in memory. The service does not write audio recordings to disk or upload them. Only a pending request is held for review. Once loaded into the app it remains in the input field until edited, submitted or the page closes. Do not use around private conversations without consent. Recognition can miss the name or trigger accidentally.

This build uses com.alphacephei:vosk-android:0.3.75 and vosk-model-small-en-us-0.15 (Apache 2.0, https://alphacephei.com/vosk/models). Gradle fetches both at build time. Native library compatibility, voice detection, battery impact and Android builds still need device testing. No voice sample is needed in chat.

# ALEXA for Manju

Personal Android prototype for Android 8 or newer. Independent of Amazon. The Kotlin activity hosts a bundled HTML/CSS/JavaScript interface in WebView. Local commands use rules and localStorage. No account or key is required for these.

## Build on Windows

1. Install Android Studio from https://developer.android.com/studio and finish setup. In SDK Manager install Android SDK Platform 35 and Build-Tools 34.0.0. Use JDK 17 or 21. The script checks the default Android Studio install and SDK locations. For custom locations set JAVA_HOME and ANDROID_HOME.
2. Extract the ZIP. Open the Alexa folder containing Build.ps1 in File Explorer. Type powershell in the address bar and press Enter.
3. Run the following command. The script downloads Gradle 8.9, checks the distribution checksum and runs assembleDebug. First build requires internet, including a roughly 40 MB English model download.

    powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\Build.ps1

If Windows blocks downloaded scripts, inspect Build.ps1 first and use its Properties > Unblock option if you trust the file. Run the command again.

4. Copy Alexa.apk to the phone. Open it in Files, review the installation prompt and install. If required, temporarily allow installation from your file manager and disable that permission afterwards. This is a personal debug build. Keep the same signing key for upgrades.

## Optional GitHub build

Place the contents of Alexa including .github at the root of your own private repository. From Actions choose Build ALEXA > Run workflow. When successful download the Alexa-debug artifact and unzip it. Hosted runner usage may count against account limits. Different runners can sign builds with different debug keys. Uninstalling to switch signatures deletes local notes. No repository was created for you.

## First use

- Tap the orb, speak, review the transcript and press Send. For optional hands-free mode see the setup above. Speech language choices are English, Hindi and Kannada. Recognition and spoken output depend on installed services and may use the internet even with AI disabled. Use typing with spoken replies off for local-only use.
- Type help for English commands. Try “remember exam on Friday”, “show notes”, “add task revise networks”, “25 × 4” and “time”. Planner tasks have no automatic alerts. Use Set alarm to open Clock and verify the saved time. Calls open the dialler. Flashlight needs camera permission.
- Settings > Online AI accepts a Gemini API key for the current page session. Only use a free project with billing disabled. Check eligibility and quotas at https://ai.google.dev/gemini-api/docs/pricing and create your own key at https://aistudio.google.com/apikey if available. Never put the key in code, GitHub or chat. This private client makes direct requests and is unsuitable for embedding a shared key. Each approved question is sent separately to Gemini 3.1 Flash-Lite. No automatic uploads of notes or previous chat. Avoid sensitive questions. Network, API restrictions, free-tier quotas and model availability can prevent replies.
- Notes and tasks are unencrypted in app storage. Settings can clear them. Reloading clears the session key and chat. Rotating the phone may also restart the session. Browser data is separate and local file storage depends on browser support.
- For the standalone version open app/src/main/assets/index.html in a modern browser. Device actions require Android.

## Verification

Run node test.cjs with Node 20+ to check local parsing, persistence between simulated sessions, phone requests and AI consent with mocks. Before relying on the app, build and test on a phone. Check denied camera access, launch an installed app, cancel a call, verify an alarm, restart after saving a task, test microphone permissions and try an approved nonprivate AI question. No on-device or live AI tests have been run.
