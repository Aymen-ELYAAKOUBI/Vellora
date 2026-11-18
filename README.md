# Vellora

Vellora est une application Android de suivi de l'hydratation quotidienne, fonctionnant hors ligne et permettant d'enregistrer sa consommation d'eau, de fixer des objectifs personnalisés et de bénéficier de conseils pratiques.

## Contexte

- **Module** : Composant Android (M205)
- **Filière** : Développement Mobile (2ème année)
- **Année scolaire** : 2026/2027
- **Auteur** : Aymen EL YAAKOUBI
- **Groupe** : DEVOAM202

## Présentation

Vellora permet à chaque utilisateur de créer un compte local sécurisé sur son appareil, d'établir un objectif quotidien d'hydratation en millilitres ou en litres, d'enregistrer ses verres d'eau au fil de la journée et de visualiser sa progression sur la semaine grâce à un graphique interactif. L'ensemble des données (profil, historique des objectifs et enregistrements d'eau) est stocké localement et de manière autonome sur l'appareil.

## Fonctionnalités

- **Présentation d'accueil (Onboarding)** : Parcours de découverte en 3 étapes guidées lors du premier démarrage de l'application.
- **Gestion des comptes locaux** :
  - Création de compte avec validation de la majorité (18 ans minimum).
  - Sécurisation du mot de passe par hachage fort (PBKDF2 avec HMAC-SHA256 et sel individuel).
  - Connexion locale, déconnexion et possibilité de basculer facilement entre plusieurs comptes enregistrés sur l'appareil.
- **Tableau de bord** :
  - Synthèse de la consommation du jour (en litres) et rappel de l'objectif quotidien.
  - Calcul du pourcentage d'atteinte de l'objectif en temps réel.
  - Graphique à barres représentant la consommation quotidienne sur la semaine écoulée.
- **Enregistrement des consommations** :
  - Ajout rapide par boutons prédéfinis (250 ml, 500 ml, 750 ml).
  - Boîte de dialogue pour saisir une quantité personnalisée (de 1 ml à 3 000 ml).
  - Liste de l'historique des boissons enregistrées pour la journée en cours.
- **Suivi des objectifs** :
  - Saisie d'un objectif quotidien personnalisé (compris entre 250 ml et 10 000 ml).
  - Historique horodaté des objectifs précédemment enregistrés et statut d'accomplissement.
- **Assistant Gemini Hydration AI** :
  - Interface d'assistance intelligente dédiée à la santé et à l'hydratation.
  - Support multilingue (français, anglais, arabe) adaptatif.
  - Option d'envoi et d'attachement de photos pour analyse interactive.
- **Paramètres et personnalisation** :
  - Gestion de l'apparence : choix entre thème Clair, Sombre ou Système.
  - Sélection de la langue d'affichage (Français, Anglais, Arabe).
  - Choix du pays de résidence.
  - Rappels d'hydratation planifiés toutes les 2 heures via des notifications locales (WorkManager).
  - Raccourci vers la modification de l'objectif quotidien.

## Navigation

L'application s'articule autour d'une barre de navigation inférieure (`BottomNavigationView`) comprenant 4 onglets principaux :

- **Tableau** (`nav_dashboard`) : Vue principale résumant la consommation du jour, le pourcentage d'objectif et le graphique de la semaine.
- **Objectifs** (`nav_goals`) : Écran de suivi de l'objectif courant, de saisie d'un nouveau quota et de consultation de l'historique.
- **Conseils / AI** (`nav_tips`) : Écran d'interaction avec l'assistant virtuel Gemini Hydration AI.
- **Compte** (`nav_profile`) : Gestion du profil (photo, nom, adresse e-mail, date de naissance, basculement de compte, déconnexion et accès aux Paramètres).

## Captures d'écran

| Onboarding (Étape 1 sur 3) | Création de compte | Connexion |
| :---: | :---: | :---: |
| <img src="screenshots/onboarding.jpg" width="220"> | <img src="screenshots/register.jpg" width="220"> | <img src="screenshots/login.jpg" width="220"> |

| Tableau de bord | Ajouter de l'eau | Quantité personnalisée |
| :---: | :---: | :---: |
| <img src="screenshots/dashboard.jpg" width="220"> | <img src="screenshots/add_water.jpg" width="220"> | <img src="screenshots/custom_amount.jpg" width="220"> |

| Suivi des objectifs | Assistant Gemini AI | Profil utilisateur |
| :---: | :---: | :---: |
| <img src="screenshots/goals.jpg" width="220"> | <img src="screenshots/ai_assistant.jpg" width="220"> | <img src="screenshots/profile.jpg" width="220"> |

| Paramètres (Mode Clair) | Paramètres (Mode Sombre) |
| :---: | :---: |
| <img src="screenshots/settings_light.jpg" width="220"> | <img src="screenshots/settings_dark.jpg" width="220"> |

## Technologies

L'application repose sur les technologies et bibliothèques Android suivantes :

- **Langage** : Kotlin (targetSdk 37, minSdk 29, Java 11)
- **Interface utilisateur** : Dynamic View Hierarchy (Android AppCompat & Material Components)
- **Outillage Gradle & Plugins** :
  - Android Gradle Plugin : `9.5.1` (`com.android.application`)
  - Kotlin Symbol Processing (KSP) : `2.3.14` (`com.google.devtools.ksp`)
- **Bibliothèques principales** :
  - `androidx.core:core-ktx` : `1.19.1`
  - `androidx.appcompat:appcompat` : `1.8.0`
  - `com.google.android.material:material` : `1.14.0`
  - `androidx.activity:activity-ktx` : `1.13.0`
  - `androidx.constraintlayout:constraintlayout` : `2.2.2`
  - `androidx.room:room-runtime` & `androidx.room:room-compiler` : `2.8.5` (Stockage SQLite local)
  - `androidx.work:work-runtime-ktx` : `2.12.0` (Planification des rappels)
  - `com.google.ai.client.generativeai:generativeai` : `0.9.0` (SDK Google Generative AI)
  - `com.github.PhilJay:MPAndroidChart` : `4.0.1` (Rendu des graphiques)
- **Bibliothèques de test** :
  - `junit:junit` : `4.13.2`
  - `androidx.test.ext:junit` : `1.3.0`
  - `androidx.test.espresso:espresso-core` : `3.7.0`

## Architecture

L'architecture du projet est organisée sous le package unique `com.example.vellora` :

```text
com.example.vellora
├── MainActivity.kt         # Activité principale (Navigation, Vues, Assistant IA, Dialogues)
├── HydrationDatabase.kt    # Base de données Room (Entities UserProfile, HydrationEntry, GoalSnapshot & DAO)
├── AccountSecurity.kt      # Securité PBKDF2/SHA256, validation e-mail et âge
└── ReminderWorker.kt       # Notification Worker planifié via WorkManager
```

## Lancer le projet

1. **Cloner le dépôt** :
   ```bash
   git clone <URL_DU_DEPOT>
   ```
2. **Ouvrir dans Android Studio** :
   - Ouvrez Android Studio (Ladybug ou version supérieure compatible avec AGP 9.5).
   - Sélectionnez *Open* et pointez sur le dossier racine du projet `ProjetN2`.
3. **Synchroniser Gradle** :
   - Laissez Android Studio télécharger les dépendances et exécuter la synchroniser Gradle (`Sync Project with Gradle Files`).
4. **Exécuter l'application** :
   - Lancez la configuration `app` sur un émulateur Android (API level 29 ou supérieur) ou un appareil physique.
5. **Configuration d'une clé API Gemini (Optionnel)** :
   - Si vous utilisez le SDK officiel Google Generative AI (`com.google.ai.client.generativeai`), la clé s'injecte lors de l'instanciation de `GenerativeModel(modelName = "gemini-1.5-flash", apiKey = ...)` ou via les SharedPreferences `vellora_prefs` sous la clé `gemini_api_key`. Ne commitez jamais de clé API privée dans le code source.

## Pistes d'amélioration

1. **Widget d'écran d'accueil (AppWidget)** : Permettre à l'utilisateur d'ajouter un verre d'eau en un clic depuis l'écran d'accueil sans ouvrir l'application.
2. **Synchronisation ou exportation des données** : Offrir une fonctionnalité d'exportation/importation de l'historique au format CSV ou JSON pour la sauvegarde personnelle.
3. **Prise en compte d'autres boissons** : Permettre d'enregistrer d'autres types de boissons (café, thé, jus) avec un facteur d'hydratation spécifique.
