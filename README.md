# NEXUS-Z Android

1. Android Studio (Koala+) me **Open** -> is folder ko chuno. Gradle sync hone do (internet chahiye).
2. Phone par USB debugging ON karke **Run**, ya Build > Build APK(s).
3. Web app ka code: `app/src/main/assets/index.html` (yahi PWA wali file hai).
4. Settings > Apps > NEXUS-Z > Battery > **Unrestricted** karo, warna screen off me connection toot sakta hai.

## Bina PC ke APK (GitHub Actions)
1. github.com par free account banao, naya repo banao.
2. Is folder ki saari files (`.github` folder samet) repo me upload karo.
3. Repo > **Actions** tab > "Build APK" run hone do (~5-8 min).
4. Run khulne par neeche **Artifacts** me `NexusZ-debug-apk` download karo, zip se `app-debug.apk` nikalo, phone par install karo.
