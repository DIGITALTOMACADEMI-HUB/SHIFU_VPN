# SpectreVPN v2 — notes de version

## À régler avant de compiler
1. `app/src/main/java/com/spectre/vpn/AppConfig.kt` : mets ton numéro dans `WHATSAPP_NUMBER` (format 2376XXXXXXXX, sans +) et ajuste `COVER_NAME` (le nom affiché à la place du serveur).
2. Version à distribuer : crée `keystore.properties` à la racine (storeFile, storePassword, keyAlias, keyPassword) puis `./gradlew assembleRelease`. Sans ce fichier, la version release est signée avec la clé de debug.
3. Côté bot : suis `spectrevpn_bot_config.md` (livré à côté de ce zip).

## Ce qui a changé
- **Consommation** : mesurée sur le trafic réel du moteur Xray (sortie "proxy"), plus sur le compteur de l'application. Rien n'est compté hors connexion. Compteur de secours automatique si le moteur ne fournit pas ses statistiques.
- **Temps réel** : lecture chaque seconde, envoi au serveur toutes les 5 s par le service VPN (continue même si l'écran est fermé). Un lot envoyé garde son numéro de séquence jusqu'à confirmation : jamais compté deux fois.
- **Arrêt automatique** : quota ou expiration (décision locale ou ordre du serveur `stop`).
- **Host** : décompte de 4 h fixé par le serveur ; recherche toutes les 5 min dès 3 h 40, VPN connecté ou non (alarme système, redémarre après reboot). Si le host change pendant la connexion, le moteur redémarre seul (le trafic reste bloqué pendant le changement, pas de fuite).
- **Connexion** : "Connecté" seulement quand le moteur tourne et qu'une vraie requête passe. Si aucun réseau (mode avion, données coupées) : une fenêtre demande d'activer les données mobiles et ouvre les paramètres. Si le réseau existe mais que le serveur est injoignable : connexion avec le profil enregistré (compte, host), la consommation s'accumule et part dès que le serveur répond ; quota et expiration restent contrôlés localement.
- **Sécurité** : plus de journaux du moteur (loglevel none) ; messages masqués ; proxy SOCKS ouvert supprimé ; token et config MTN chiffrés (Keystore) ; IPv6 dans le tunnel ; `allowBackup` désactivé ; version release obscurcie ; identifiants du tunnel et URL API plus lisibles avec un simple "strings" (obscurcissement seulement).
- **Interface** : écran de démarrage, menu hamburger (WhatsApp, Orange, MTN, Camtel, Support en bas), bouton de connexion animé, nom de couverture à la place du serveur.
- **Profils** : Orange (principal, identique à avant), MTN (lien vless:// personnel, import/export `.spectre` chiffré), Camtel ("Profil à venir").

## Limites connues
- Ce projet n'a PAS pu être compilé ni testé sur un téléphone dans mon environnement (pas de Gradle ni de SDK Android). Le code a été relu et vérifié statiquement ; compile-le et teste : connexion, coupure, changement de host, import/export MTN.
- Le format exact de `queryAllOutboundTrafficStats()` n'est pas documenté : la lecture est tolérante et détecte seule si les compteurs sont remis à zéro. Vérifie dans l'onglet Journal le message "Compteur du moteur prêt" (sinon "Compteur de secours activé").
- Tous les clients partagent le même identifiant VLESS dans le tunnel. Pour mesurer exactement qui consomme côté serveur Xray, il faut un identifiant par client sur le serveur.
- Profil MTN : consommation non suivie (pas de token).

## Logo
Icône adaptative Android 8+ (res/drawable*/ic_launcher_*.xml) et icônes PNG (res/mipmap-*). Aperçu : logo_spectre_512.png. Pour regénérer les PNG : `python3 tools/make_icons.py` (Pillow). Le même fantôme est dessiné dans l'écran de démarrage et le menu.
