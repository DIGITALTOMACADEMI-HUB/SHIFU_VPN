# GUIDE COMPLET — Panel + Serveur (Bots.Business) + Application ARES VPN

Votre bot : **Panelares_bot** (#3015940). Il est « Fonctionnel » mais sans commandes : on les ajoute ci-dessous.

## Vue d'ensemble (à lire d'abord)
```
Client (app ARES VPN) ──┐
                        ├──►  Votre bot Bots.Business  (commandes = le « serveur » : clés, forfaits, quotas)
Revendeur (panel)  ─────┘
```
- Le **bot** est le cerveau : il enregistre les clés SSH, les forfaits et la consommation.
- Le **panel** (revendeur) parle au bot pour créer des utilisateurs / clés.
- L'**app** parle au bot pour activer la clé et envoyer la consommation.
- Les deux trouvent le bot grâce à **2 liens webhook** (un par commande `/receive-event` et `/ssh-event`).

---
## ÉTAPE 1 — Votre identifiant Telegram
1. Sur Telegram, écrivez à **@userinfobot** : il répond avec « Id : 123456789 ». Notez ce nombre.
2. Ouvrez **votre bot Panelares_bot** sur Telegram (dans Bots.Business : Tableau de bord → « Ouvrir »), appuyez sur **Démarrer / /start**.
   (Sans ça, le bot ne vous connaît pas encore.)

## ÉTAPE 2 — Créer les commandes dans Bots.Business
Onglet **Commandes** → bouton **+ / Nouvelle commande**. Pour chaque ligne du tableau :
- **Nom de la commande** : exactement celui de la colonne 1 (avec le `/`, tirets ou underscores comme indiqué).
- **Code** : ouvrez le fichier indiqué (dossier `serveur/`), **Sélectionner tout → Copier**, puis collez dans la zone de code de la commande (Réponse / Code JavaScript selon l'écran). Enregistrez.

| Commande | Fichier à copier | Pour quoi |
|---|---|---|
| `/receive-event` | serveur/receive-event.js | Cerveau du panel (revendeurs, clients) |
| `/ssh-event` | serveur/ssh/ssh-event.js | Cerveau SSH (app + panel) |
| `/mes_liens` | serveur/mes_liens.js | Affiche vos 2 liens (étape 3) |
| `/reseller_add` | serveur/reseller_add.js | Créer un revendeur + son token |
| `/ssh_server_add` | serveur/ssh/ssh_server_add.js | Ajouter un serveur SSH |
| `/ssh_server_list` | serveur/ssh/ssh_server_list.js | Lister les serveurs |
| `/ssh_server_show` | serveur/ssh/ssh_server_show.js | Détails d'un serveur |
| `/ssh_server_set` | serveur/ssh/ssh_server_set.js | Modifier un serveur / défaut |
| `/ssh_server_del` | serveur/ssh/ssh_server_del.js | Supprimer un serveur |
| `/ssh_key_create` | serveur/ssh/ssh_key_create.js | Créer une clé (admin) |
| `/ssh_key_list` | serveur/ssh/ssh_key_list.js | Lister les clés |
| `/ssh_key_delete` | serveur/ssh/ssh_key_delete.js | Supprimer une clé |
| `/ssh_set`, `/ssh_show` | serveur/ssh/ssh_set.js, ssh_show.js | Compatibilité (facultatif) |
| `/mtn_set`, `/mtn_show` | serveur/mtn_*.js | Profil MTN (facultatif, pas nécessaire en SSH) |

**Votre ID Telegram (8744826630) est déjà écrit dans tous les fichiers** : vous n'avez rien à modifier, copiez-collez tel quel.
Ne remplacez jamais cet ID par celui d'une autre personne : elle aurait le contrôle total de votre bot.

## ÉTAPE 3 — Où trouver les liens webhook
Bots.Business n'affiche pas ces liens dans un menu : c'est le bot lui-même qui les génère.
0. **Installez d'abord la bibliothèque « Webhooks »** dans votre bot : Bots.Business → votre bot → menu **Libraries (Bibliothèques)** → cherchez **Webhooks** → **Install**. Sans elle, `/mes_liens` affiche l'erreur « getUrlFor ».
1. Vérifiez que `/receive-event`, `/ssh-event` et `/mes_liens` existent (étape 2) avec votre ID.
2. Dans Telegram, ouvrez votre bot et envoyez : `/mes_liens`
3. Le bot répond avec **2 messages** :
   - `LIEN 1 (receive-event)` → de la forme `https://api.bots.business/v1/bots/3015940/new-webhook?...command=%2Freceive-event...`
   - `LIEN 2 (ssh-event)` → idem avec `%2Fssh-event`
4. Copiez chaque lien en entier (appui long → Copier). Gardez-les privés (ne les mettez pas sur GitHub).
5. Une fois copiés, vous pouvez supprimer la commande `/mes_liens`.
Si le bot répond « Erreur : … » : une des deux commandes n'existe pas encore, ou son nom est mal écrit.

## ÉTAPE 4 — Serveur SSH et revendeur (dans Telegram, sur votre bot)
1. Ajouter un serveur SSH :
   `/ssh_server_add CM Douala_1 mon.serveur.com 80 utilisateur motdepasse`
   (pays, nom, host, port, utilisateur SSH, mot de passe, et en option le payload).
2. Le mettre par défaut : `/ssh_server_set S1 defaut`
3. Vérifier : `/ssh_server_list`
4. Créer votre revendeur (vous-même) : `/reseller_add BØSS RĒMĀ 200 365`
   → pack de 200 Go valable 365 jours. Pour illimité : `/reseller_add BØSS RĒMĀ illimite 365`.
   Le bot répond avec un **TOKEN** de 32 caractères : c'est votre mot de passe pour le panel. Sauvegardez-le.

## ÉTAPE 5 — Panel
1. Dans le dossier du panel, ouvrez `config.js` et remplacez :
   - `COLLER_ICI_LE_LIEN_DE_/receive-event` par le LIEN 1
   - `COLLER_ICI_LE_LIEN_DE_/ssh-event` par le LIEN 2
   (gardez les guillemets, un seul lien par ligne)
2. Utilisez le panel de la même façon qu'avant : pour obtenir l'APK, reconstruisez-le avec votre outil habituel (l'ancien `PanelUI.apk` contenait les anciens liens et ne marchera pas avec votre bot).
3. Ouvrez le panel → connectez-vous avec le **TOKEN** de l'étape 4.
4. Menu **Utilisateurs SSH** → créer un utilisateur (nom, Go, jours, serveur) → copier sa clé `SSH-XXXX-XXXX-XXXX-XXXX`.

## ÉTAPE 6 — Application
1. Dans le dossier de l'application, lancez (ordinateur ou Termux) :
   `python3 tools/set_api.py "LIEN_1" "LIEN_2"`
   (ou envoyez-moi les 2 liens, je mets tout et je renvoie le zip)
2. Compilez (voir LISEZ-MOI-BUILD.txt).
3. Signature : `sh tools/make_keystore.sh` (une seule fois), puis copiez `keystore.properties.example` en `keystore.properties`.
   Conservez `ares.jks` + mot de passe. Jamais sur GitHub (déjà dans .gitignore).
4. Installez l'APK : l'app s'installe sous `com.aresvpn.client`, sans toucher à l'application de l'ancien vendeur.
5. Ouvrez l'app, collez la clé SSH du client → « Activer » → connectez.

## ÉTAPE 7 — Tester tout le circuit
1. Panel : créer un utilisateur 1 Go / 7 jours → copier la clé.
2. App : coller la clé → l'accueil affiche le nom, le forfait, l'expiration.
3. Connecter le VPN → panel : l'utilisateur apparaît « connecté » et la consommation monte.

## Erreurs fréquentes
| Message | Cause | Solution |
|---|---|---|
| « Serveur non configuré dans l'application » | liens pas encore mis dans l'app | étape 6.1 |
| Panel : alerte « Panel non configuré » | `config.js` pas rempli | étape 5.1 |
| `reseller_not_found` / « Token revendeur invalide » | mauvais token ou revendeur pas créé | `/reseller_add` (étape 4.4) |
| « ⛔ Accès réservé aux administrateurs » | votre ID n'est pas dans `ADMIN_IDS` de cette commande | étape 2 (ID) |
| `key_not_found` / `invalid_key` dans l'app | clé mal copiée ou supprimée | recréer dans le panel |
| `key_expired` / `quota_exhausted` | forfait terminé | créer une nouvelle clé |
| `ssh_not_configured` | aucun serveur SSH enregistré ou pas de défaut | étape 4.1–4.2 |
| Erreur « getUrlFor » au `/mes_liens` | bibliothèque **Webhooks** non installée | installez-la (étape 3, point 0) |
| Autre erreur au `/mes_liens` | commande `/receive-event` ou `/ssh-event` manquante ou mal nommée | étape 2 |

## Sécurité
- Ne publiez jamais : les liens webhook, `ares.jks`, `keystore.properties`, les mots de passe SSH.
- Seuls les ID de la liste `ADMIN_IDS` peuvent utiliser les commandes admin.

---

## DASHBOARD ADMIN (dossier `admin/`) — pour gérer revendeurs, clés et serveurs

Adresse après hébergement : `https://VOTRE-SITE.netlify.app/admin/`

### A. Dans Bots.Business — créez 2 nouvelles commandes (copier-coller le contenu du fichier)
| Commande | Fichier |
|---|---|
| `/admin-event` | `serveur/admin-event.js` (ou `admin-event.txt` dans COMMANDES_BOT.zip) |
| `/admin_token` | `serveur/admin_token.js` |

Remplacez aussi le contenu de `/mes_liens` par le nouveau `mes_liens` et de `/reseller_add` par la nouvelle version.

### B. Dans Telegram
1. `/admin_token` → le bot vous donne votre **TOKEN ADMIN** (votre mot de passe du dashboard). Ne le partagez jamais.
2. `/mes_liens` → vous recevez le **LIEN 3 (admin-event)**.
3. Mettez ce lien dans `admin/config.js` à la place de `COLLER_ICI_LE_LIEN_DE_/admin-event` (ou envoyez-le moi, je le fais).

### C. Hébergement Netlify
Déposez tout le dossier du panel sur Netlify (app.netlify.com/drop). Le panel revendeur est à la racine `/`, le dashboard admin à `/admin/`.

### D. Utilisation
- **Revendeurs → Nouveau revendeur** : nom, email, WhatsApp, Go, jours. Une clé est générée. Bouton « Accès » : copier le message ou l'envoyer par WhatsApp.
- Revendeur déjà créé avec l'ancienne commande ? Bouton **Importer** + son token.
- **+ Go / jours** pour recharger, **Suspendre / Réactiver**, **Modifier** (nouvelle clé possible), **Supprimer**.
- **Clés** : toutes les clés de tous les revendeurs, recherche, suppression.
- **Serveurs** : ajouter / modifier / par défaut / activer / supprimer (le mot de passe n'est jamais affiché).
- 8 mauvais tokens de suite = blocage de 10 minutes.
