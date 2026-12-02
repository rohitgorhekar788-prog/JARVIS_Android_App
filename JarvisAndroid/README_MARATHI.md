# JARVIS – Android App (Dynamic Island + "Hello Jarvis")

## He kay karta?
- **Dynamic Island**: screen chya var camera javal ek kala pill dista – konatyahi app var, home screen var, JARVIS app band asla tarihi.
- **"Hello Jarvis"**: phone madhech (offline, free) wake word ekto. Bolalat ki lagech beep + island expand hoto.
- **Lagech response**: AI cha uttar stream hot ast, JARVIS pahilya vakyaasobat bolayla survat karto (poorn uttar yenyachi vaat pahat nahi).
- **Free**: AI = Groq (free, card nako), voice = phone cha built-in, wake word = Picovoice (free key).
- Island var tap = bola, long-press = app ughda. "stop" mhantla ki thambto.
- Local instant commands (internet/AI shivay): "what time is it", "today's date", "remember that ...", "clear memory".

## APK kasa banvaycha (Android Studio nako)
1. github.com var free account → **New repository** → tya madhe ya folder chya sagalya files upload kara (.github folder sahit).
2. Repository → **Actions** tab → "Build JARVIS APK" → **Run workflow**.
3. 4–6 minute nantar tya run madhe **Artifacts → JARVIS-apk** download kara → zip madhun `app-debug.apk` kadha.
4. Phone madhe APK install kara ("Install unknown apps" allow kara).

(Android Studio asel tar folder open karun **Run** daba.)

## Pahilyanda setup (5 minute)
1. **Groq key**: console.groq.com → sign up → API Keys → Create. App → Settings → "AI key".
2. **Picovoice key**: console.picovoice.ai → sign up → AccessKey copy. App → Settings → "Picovoice AccessKey".
3. Settings chya khali **Save & restart JARVIS**.
4. Home → **Activate JARVIS** → Microphone allow.
5. "Show the island over other apps" → Enable. "Keep JARVIS alive" → Allow.
6. Bola: **"Hello Jarvis"** … beep nantar prashna vichara.

## Important limits (khare sangto)
- **Sirf Android**. iPhone var closed-app wake word + overlay Apple allow karat nahi.
- Android madhe mic vaparat asel tar status bar var **hirva mic dot** dista – te system che, kadhta yet nahi.
- Xiaomi/Oppo/Vivo/Realme/Samsung: Settings → Apps → JARVIS → **Autostart ON** + Battery **No restriction**, nahi tar OS service maarto.
- Phone restart kelyavar JARVIS app ek vela ughda ani Activate daba (Android 14 background-mic block karto).
- Wake word "Jarvis" ha built-in shabd ahe; "Hello Jarvis" mhantla tari chalto.
- Pahilyanda recognizer madhe Hindi/Marathi offline pack nasel tar online vaprto (thoda slow). Google app → Settings → Voice → Offline speech recognition madhun pack download kara.
- Ha code me ithe compile karun pahilela nahi (build tools nahit). Build madhe error aala tar error text paathva, mi fix karen.
