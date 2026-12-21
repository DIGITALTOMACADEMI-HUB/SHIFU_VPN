# ARES VPN v5 : nouveautés

## Design (comme l'aperçu)
- Thème toujours sombre (bleu nuit) + accent « Aurore » menthe/cyan (autres couleurs dans Paramètres).
- Police Inter (embarquée dans assets/fonts, licence SIL OFL) + chiffres en monospace.
- Barre du bas flottante : Accueil · Historique · Profil · Alertes.
- Accueil : Bienvenue + nom, bouton, pastille « Protection active », Ping + graphique, Réception/Envoi, carte Forfait (gros volume restant + anneau %).
- Profil : avatar à initiales, badge Actif, Expiration, Votre forfait (Total / Utilisé / Restant), lignes de réglages.
- Alertes : expiration proche, consommation élevée, forfait terminé, accès non activé.

## Menu latéral
- Orange, MTN et Camtel retirés. Il reste WhatsApp, Paramètres, Clé SSH, Support.
- (Le code Orange/MTN est toujours dans le projet mais n'est plus accessible : l'app fonctionne uniquement avec la clé SSH.)

## Clé SSH
- À la première ouverture (et à chaque fois qu'il n'y a pas de clé), une fenêtre animée demande la clé SSH : bouton Coller, détection automatique dans le presse-papiers, bouton Activer. Une clé collée au milieu d'un message est reconnue.

## Messages animés
- Les messages de l'app arrivent en glissant, s'écrivent lettre par lettre puis disparaissent (icône ✓ ou ⚠).
- Textes d'état animés (Connecté / Ouverture du tunnel… avec points qui bougent), pastille et pages avec fondu.

## Connexion rapide
- Le tunnel SSH est ouvert à l'avance (écran de démarrage, ouverture de l'app, fin d'une session) : le bouton n'a plus qu'à démarrer le moteur.
- Le moteur est préparé en parallèle de la poignée de main SSH ; vérification du moteur toutes les 40 ms au lieu de 250 ms.
- « Connecté » s'affiche dès que le tunnel est authentifié ; le contrôle réel du trafic continue en arrière-plan (coupure propre si le serveur ne répond pas).
- Nouvelles tentatives plus rapides (0,5 s au lieu de 2 s). Écran de démarrage 1,1 s au lieu de 1,7 s.
- Version 2.0 (versionCode 2) : s'installe par-dessus l'ancienne.
