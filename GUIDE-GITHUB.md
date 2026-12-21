# Compiler ARES VPN sur GitHub sans décompresser le zip

1. Crée un dépôt PRIVÉ (github.com › + › New repository).
2. Envoie le zip tel quel : « uploading an existing file » › choisis AresVPN_v5.zip › Commit changes.
3. Add file › Create new file › nom : .github/workflows/build-apk.yml › colle ceci › Commit :

name: Build APK depuis le zip
on:
  push:
    branches: [ main ]
  workflow_dispatch:
jobs:
  build:
    runs-on: ubuntu-22.04
    steps:
      - uses: actions/checkout@v4
      - name: Décompresser le zip
        run: |
          mkdir src
          unzip -q ./*.zip -d src
          ROOT=$(dirname "$(find src -name gradlew | head -1)")
          echo "ROOT=$ROOT" >> "$GITHUB_ENV"
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 11
      - name: Installer les outils Android
        run: |
          yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses > /dev/null || true
          "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platforms;android-29" "build-tools;29.0.2"
      - name: Compiler
        working-directory: ${{ env.ROOT }}
        run: |
          chmod +x gradlew
          ./gradlew assembleDebug --no-daemon
      - uses: actions/upload-artifact@v4
        with:
          name: AresVPN-apk
          path: ${{ env.ROOT }}/app/build/outputs/apk/debug/*.apk

4. Onglet Actions › Build APK depuis le zip › quand c'est vert, Artifacts › AresVPN-apk › télécharger, décompresser, installer.
5. Mise à jour : supprime l'ancien zip du dépôt, envoie le nouveau (ou Run workflow).
Si c'est rouge : copie les dernières lignes de l'étape en erreur et envoie-les.
