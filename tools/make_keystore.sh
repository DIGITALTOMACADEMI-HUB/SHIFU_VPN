#!/bin/sh
# Crée VOTRE clé de signature (une seule fois). Gardez le fichier ares.jks et le mot de passe : sans eux,
# vous ne pourrez plus mettre à jour l'application chez vos clients.
# Ne publiez JAMAIS ares.jks ni keystore.properties sur GitHub.
keytool -genkeypair -v -keystore ares.jks -alias ares -keyalg RSA -keysize 2048 -validity 10000
echo "Créez maintenant keystore.properties (voir keystore.properties.example)"
