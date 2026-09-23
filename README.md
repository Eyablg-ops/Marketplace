# Auth Microservice

Microservice d'**authentification** de la marketplace (mots de passe + JWT + OAuth2 Google).

> **Ta part** : auth + payment · **Partenaire** : discovery (Eureka) + notification (consomme les événements payment).

---

## Sommaire

1. [Qu'est-ce qu'on construit ?](#1-quest-ce-quon-construit)
2. [La stack](#2-la-stack)
3. [Architecture en couches](#3-architecture-en-couches)
4. [Les concepts clés à connaître](#4-les-concepts-clés-à-connaître)
5. [Le flux d'inscription (register + vérification email)](#5-le-flux-dinscription-register--vérification-email)
6. [Le flux de connexion (login)](#6-le-flux-de-connexion-login)
7. [Le flux de rafraîchissement et de déconnexion](#7-le-flux-de-rafraîchissement-et-de-déconnexion)
8. [L'oubli de mot de passe](#8-loubli-de-mot-de-passe)
9. [Le changement de mot de passe (connecté)](#9-le-changement-de-mot-de-passe-connecté)
10. [La connexion avec Google (OAuth2)](#10-la-connexion-avec-google-oauth2)
11. [Schéma d'ensemble](#11-schéma-densemble)
12. [Endpoints (API REST)](#12-endpoints-api-rest)
13. [Les tables de la base](#13-les-tables-de-la-base)
14. [Comment lancer le projet](#14-comment-lancer-le-projet)
15. [Structure des fichiers et rôle de chacun](#15-structure-des-fichiers-et-rôle-de-chacun)
16. [Intégration future (merge avec payment + partenaires)](#16-intégration-future-merge-avec-payment--partenaires)

---

## 1. Qu'est-ce qu'on construit ?

Un **microservice auth** = un petit programme qui tourne en permanence sur le port **8080** et qui s'occupe **uniquement** de répondre à la question « qui es-tu ? ».

Pense à un **restaurant** (suite de la métaphore du microservice payment) :

| Microservice | Resto | Rôle |
|---|---|---|
| **Frontend** | le client | veut entrer, dit son identité |
| **AuthController** | le serveur | reçoit les demandes (requêtes HTTP) |
| **AuthServiceImpl** | le chef | prend les décisions (la logique métier) |
| **Repository** | le stock | range/sort les ingrédients (requêtes SQL) |
| **Database** | le frigo | stocke les choses (les lignes `users`) |
| **JwtService** | la machine à badges | fabrique et vérifie le badge JWT |
| **EmailService** | le coursier | envoie les emails de vérification/réinitialisation |
| **Google (OAuth2)** | la carte d'identité officielle | prouve qui tu es (connexion "Sign in with Google") |
| **JwtAuthenticationFilter** | le videur | vérifie ton badge avant de te laisser passer |

**Ce qu'il NE fait PAS** : auth ne s'occupe ni des paiements, ni des produits, ni des notifications. Il dit juste « oui tu peux entrer » (il émet un badge) ou « non » (il répond 401/403).

Le frontend et le backend sont **deux programmes séparés**. Ils communiquent uniquement par **requêtes HTTP**. Quand les autres microservices (payment, notification) reçoivent une requête, ils vérifient le badge avec le **même secret** : tout le monde parle de la même monnaie.

---

## 2. La stack

| Concern | Technologie | Pourquoi |
|---|---|---|
| Runtime | Java 21 + Spring Boot 4.1.0 | identique à `payment` |
| API | Spring MVC REST (`@RestController`) | les endpoints |
| Base de données | PostgreSQL (port **5432**) | `auth_db`, distincte de celle de payment |
| Persistance | Spring Data JPA + Hibernate | requêtes sans écrire de SQL |
| Sécurité | Spring Security + **JWT HS256** + BCrypt + OAuth2 client (Google) | badge signé, mots de passe hachés, "Sign in with Google" |
| Email | JavaMail (`spring-boot-starter-mail`, SMTP Gmail) | vérification email + réinitialisation de mot de passe |
| Build | **Maven** (`pom.xml`) | compilation + dépendances + packaging |

**Les 3 briques de sécurité, rôles distincts** :
- **BCrypt** : hache le mot de passe. Irréversible, jamais stocké en clair.
- **JWT (access token)** : le badge *stateless* (15 minutes). Prouve tout, aucune session à stocker.
- **Refresh token** : le ticket de prolongation (30 jours), stocké en **base** pour pouvoir être révoqué.

---

## 3. Architecture en couches

On organise le code en couches où **chacune a UN seul métier** :

```
Requête HTTP
    │
    ▼
SecurityConfig ──► règles : /api/v1/auth/**, /oauth2/**, /login/** publics,
    │              tout le reste exige un badge valide
    │
    ▼
JwtAuthenticationFilter ──► si "Authorization: Bearer <jwt>" → vérifie la signature
    │                       (JwtService) + l'utilisateur existe en base → le connecte
    │                       (SecurityContext = "le videur a dit OK")
    ▼
AuthController ──► reçoit le JSON, délègue, renvoie les réponses
    │
    ▼
AuthServiceImpl (le chef : orchestration)
    ├──► UserRepository ──► base de données (users)
    ├──► JwtService ──► fabrique/vérifie le JWT (HS256, subject = email)
    ├──► RefreshTokenService ──► crée/vérifie/révoque les refresh tokens (en base)
    ├──► VerificationTokenService ──► crée/vérifie les tokens de validation email (en base)
    ├──► PasswordResetTokenService ──► crée les tokens de reset mot de passe (en base)
    └──► EmailService ──► SMTP : mails de vérification + reset
```

**Règles d'or** :
- Le **Controller est mince** (que de l'aiguillage).
- Le **Service est le chef** (toute la logique métier).
- Le **Repository** ne fait que des queries.
- **JwtService est le SEUL** fichier qui sait fabriquer/vérifier les JWT.

---

## 4. Les concepts clés à connaître

### Le mot de passe n'est JAMAIS stocké en clair

- À l'inscription, on passe le mot de passe dans **BCrypt** (`passwordEncoder.encode(...)`) → on stocke le **hash**.
- À la connexion, on compare avec `passwordEncoder.matches(motDePasseSaisi, hash)`. Si BCrypt trouve une correspondance → OK.
- Même si on volait la base, il faudrait des milliers d'années pour retrouver les mots de passe (et chaque hash a un sel aléatoire).

### Le JWT : le badge d'accès (15 minutes)

- Fabriqué par **JwtService** : un document signé avec une **clé secrète partagée** (`JWT_SECRET`, identique dans toute la marketplace).
- **Claims** dedans : `subject` = l'**email**, `issuedAt`, `expiration`.
- **Signature HS256** : impossible à falsifier sans le secret.
- `JWT_SECRET` est décodé en **Base64** (`Decoders.BASE64.decode`) — il faut le MÊME décodage partout (auth, payment, notification), sinon les signatures ne correspondent pas.
- **Stateless** : le serveur n'a aucun enregistrement du badge. S'il est signé et pas expiré, il est valable. Point.
- Durées : access token = `900000` ms = **15 minutes** ; refresh token = `2592000000` ms = **30 jours**.

### Le refresh token : le ticket de prolongation (30 jours)

- **Problème** : un badge de 15 min est sûr, mais le client ne doit pas se reconnecter toutes les 15 min.
- **Solution** : une pièce longue durée (30 jours), stockée **en base** (table `refresh_tokens`) avec un flag `revoked`.
- Le client l'utilise sur `/auth/refresh` → obtient un **nouveau** access token.
- Pourquoi en base ? Pour pouvoir **révoquer** sur logout (flag `revoked = true`). Un JWT, lui, ne peut pas être révoqué (stateless).

### Les tokens à usage unique (UUID)

- **VerificationToken** : créé à l'inscription, valable **24 heures**, consommé sur `/auth/verify?token=...`. Après vérification, il est **supprimé** de la base.
- **PasswordResetToken** : créé sur /auth/forgot-password, valable **30 minutes**, un seul par utilisateur (le précédent est supprimé).
- Ce ne sont PAS des JWT : ce sont simplement de longues chaînes aléatoires UUID, qui servent de **lien magique** dans un email.

### Le SecurityContext (le "videur a dit OK")

- `JwtAuthenticationFilter` intercepte chaque requête. S'il trouve un badge : il vérifie la signature, puis **vérifie que l'utilisateur existe encore en base** (un utilisateur supprimé ne doit plus pouvoir entrer), puis met l'identité dans le `SecurityContextHolder`.
- Dans un controller, `authentication.getName()` = l'**email du badge** (exemple : `/change-password`).

### La double porte de sécurité

1. **Possession du badge** (JWT valide) → tu passes le videur.
2. **Existence en base** (l'utilisateur existe et son email correspond) → vérifié par le filtre.

Les deux sont nécessaires. C'est plus strict que le simple "signature OK" du microservice payment (qui, lui, n'a pas accès à la table `users`).

---

## 5. Le flux d'inscription (register + vérification email)

Exemple concret : **Eya** s'inscrit avec `eyagmail@gmail.com`.

```
[1]  POST /api/v1/auth/register          (public, pas de badge)
     { "firstName": "Eya", "lastName": "G",
       "email": "eyagmail@gmail.com", "password": "secret123" }
         │
         ▼
[2]  AuthServiceImpl.register
     - UserRepository.existsByEmail(...) → si déjà pris, erreur "Email already exists"
     - crée l'utilisateur EN MÉMOIRE :
       email, firstName, lastName,
       passwordHash = BCrypt(motDePasse),  ← jamais le mot de passe en clair
       role = USER, enabled = false,       ← pas encore vérifié !
       provider = LOCAL
     - userRepository.save(...)  →  INSERT en base
         │
         ▼
[3]  VerificationTokenService.createVerificationToken(user)
     - token = UUID aléatoire, expiry = maintenant + 24 heures
     - INSERT en base (table verification_tokens)
         │
         ▼
[4]  EmailService.sendVerificationEmail(email, token)
     → Gmail (SMTP) envoie un email contenant le lien :
       http://localhost:8080/api/v1/auth/verify?token=<UUID>
         │
         ▼
[5]  RÉPONSE : 200 OK
     { "id": 1, "email": "eyagmail@gmail.com",
       "message": "Registration successful. Please verify your email." }
```

**Un peu plus tard, Eya clique sur le lien dans l'email.**

```
[6]  GET /api/v1/auth/verify?token=<UUID>           (public)
         │
         ▼
[7]  VerificationTokenService.verifyToken(token)
     - findByToken → si le token n'existe pas → "Invalid verification token"
     - si expiré (> 24h) → "Verification token expired"
     - user.setEnabled(true)  →  UPDATE (le compte est activé !)
     - le token est SUPPRIMÉ (à usage unique)
         │
         ▼
[8]  RÉPONSE : 200 OK  "Email verified successfully"
```

**Pourquoi `enabled = false` au départ ?** Pour être sûr que l'adresse email appartient vraiment à la personne. Sans cette étape, n'importe qui pourrait créer un compte avec l'email d'un autre.

**Si l'email n'arrive pas** : `POST /api/v1/auth/resend-verification` avec l'email → crée un nouveau token et renvoie l'email (erreur si le compte est déjà activé).

---

## 6. Le flux de connexion (login)

```
[1]  POST /api/v1/auth/login          (public)
     { "email": "eyagmail@gmail.com", "password": "secret123" }
         │
         ▼
[2]  AuthServiceImpl.login
     - userRepository.findByEmail(...) → si absent → "Invalid email or password"
     - passwordEncoder.matches(saisi, hash) → si faux → même message générique
       (on ne révèle JAMAIS si c'est l'email ou le mot de passe qui est faux — anti-hacking)
     - si enabled == false → "Please verify your email first."
         │
         ▼
[3]  Deux badges fabriqués :
     - ACCESS TOKEN  : jwtService.generateToken(email)
                       = JWT signé, subject=email, expiration +15 min (stateless)
     - REFRESH TOKEN : refreshTokenService.createRefreshToken(user)
                       = UUID, 30 jours, insert en base (l'ancien refresh token est supprimé)
         │
         ▼
[4]  RÉPONSE : 200 OK
     { "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
       "refreshToken": "5f3b9a1c-...",
       "tokenType": "Bearer",
       "expiresIn": 900 }
```

Le frontend garde ces deux tokens et :
- **access token** : l'envoie dans chaque requête → `Authorization: Bearer eyJhbGciOiJIUzI1NiJ9...`
- **refresh token** : le range en sécurité (stockage local) pour recharger un access token.

---

## 7. Le flux de rafraîchissement et de déconnexion

### /auth/refresh — quand le badge expire

```
[1]  POST /api/v1/auth/refresh        (public, on envoie NOTRE refresh token)
     { "refreshToken": "5f3b9a1c-..." }
         │
         ▼
[2]  RefreshTokenService.verifyRefreshToken(refreshToken)
     - findByToken → existe ? sinon "Refresh token not found"
     - revoked ? → "Refresh token revoked"
     - expiry dépassé (30 jours) ? → "Refresh token expired"
     Les 3 contrôles. On récupère alors l'utilisateur lié.
         │
         ▼
[3]  jwtService.generateToken(user.getEmail())   → NOUVEAU access token +15 min
         │
         ▼
[4]  RÉPONSE : 200 OK  { "accessToken": "...", "tokenType": "Bearer", "expiresIn": 900 }
```

### /auth/logout — détruire la session

```
[1]  POST /api/v1/auth/logout         (public, on envoie notre refresh token)
     { "refreshToken": "5f3b9a1c-..." }
         │
         ▼
[2]  RefreshTokenService.revokeRefreshToken(refreshToken)
     - findByToken → existe ? sinon "Refresh token not found"
     - setRevoked(true) → UPDATE en base
         │
         ▼
[3]  RÉPONSE : 200 OK  { "message": "Logout successful" }
```

**Pourquoi ça marche ?** Le refresh token est désormais marqué `revoked` en base : `/auth/refresh` le refusera ("Refresh token revoked"). L'access token, lui, survit jusqu'à son expiration naturelle — c'est le compromis habituel du JWT (maximum 15 min de "survie" après logout).

---

## 8. L'oubli de mot de passe

```
[1]  POST /api/v1/auth/forgot-password   (public)
     { "email": "eyagmail@gmail.com" }
         │
         ▼
[2]  AuthServiceImpl.forgotPassword
     - findByEmail (...) → si l'email n'existe pas, on ne fait RIEN
       (important : on ne révèle pas si l'email est connu → anti-fishing)
         │
         si l'utilisateur existe ▼
[3]  PasswordResetTokenService.createPasswordResetToken(user)
     - supprime l'ancien token du même utilisateur (un seul à la fois)
     - token = UUID, expiry = maintenant + 30 minutes, INSERT en base
         │
         ▼
[4]  EmailService.sendPasswordResetEmail(email, token)
     → email avec le lien :
       http://localhost:8080/api/v1/auth/reset-password?token=<UUID>
         │
         ▼
[5]  RÉPONSE : 200 OK
     { "message": "If this email exists, a password reset link has been sent." }
```

> **À compléter** : le lien `reset-password` pointe vers un endpoint qui n'existe **pas encore** dans le code (le token est bien créé et envoyé, mais il n'y a pas d'endpoint pour l'échanger contre un nouveau mot de passe). C'est le prochain morceau à implémenter — ou la page frontend qui gère elle-même ce lien.

---

## 9. Le changement de mot de passe (connecté)

Un utilisateur **connecté** (badge valide) change son mot de passe.

```
[1]  POST /api/v1/auth/change-password   (le videur vérifie le badge)
     Authorization: Bearer <access token>
     { "oldPassword": "secret123", "newPassword": "nouveau123" }
         │
         ▼
[2]  le controller récupère l'email : authentication.getName()  = le subject du JWT
         │
         ▼
[3]  AuthServiceImpl.changePassword(request, email)
     - findByEmail(email) → l'utilisateur depuis le badge
     - passwordEncoder.matches(oldPassword, hash) → sinon "Old password is incorrect"
     - on remplace le hash par BCrypt(newPassword)
     - updatedAt = maintenant
     - userRepository.save(...)  →  UPDATE
         │
         ▼
[4]  RÉPONSE : 200 OK  { "message": "Password changed successfully" }
```

L'identité vient du **badge**, jamais de la requête : personne ne peut changer le mot de passe de quelqu'un d'autre.

---

## 10. La connexion avec Google (OAuth2)

Le client clique "**Sign in with Google**" → tout se passe avec Google comme tiers de confiance.

```
[1]  Le navigateur redirige vers Google (→ /oauth2/authorization/google)
[2]  Google authentifie le client et renvoie vers /login/oauth2/code/google
     avec un paquet validé par Google (l'utilisateur est PROUVÉ par Google)
         │
         ▼
[3]  OAuth2LoginSuccessHandler.onAuthenticationSuccess
     - récupère depuis Google : email, given_name, family_name, sub (= id Google)
         │
         ▼
[4]  userRepository.findByEmail(...)
     - si l'utilisateur EXISTE déjà → on le réutilise
     - sinon → on le crée AUTOMATIQUEMENT :
       passwordHash = "" (aucun mot de passe !), provider = GOOGLE,
       providerId = <sub>, enabled = true (Google a déjà prouvé l'email)
         │
         ▼
[5]  on fabrique accessToken + refreshToken (comme un login normal)
         │
         ▼
[6]  REDIRECTION vers le frontend :
     http://localhost:3000/oauth-success?accessToken=...&refreshToken=...
     → le frontend récupère les tokens depuis l'URL et continue
```

**Différence clé avec un login classique** : ici *personne n'utilise de mot de passe*. C'est Google le tiers de confiance. Le compte est créé automatiquement au premier "Sign in with Google" (provider = GOOGLE, `enabled = true`).

---

## 11. Schéma d'ensemble

```
                         ┌──────────────── VOUS (auth) ─────────────────┐
 Browser ──(login/register/oauth)──► AuthController ──► AuthServiceImpl
                         │                │   │           │
                         │                │   │           ├──► UserRepository ──► PostgreSQL(5432, auth_db)
                         │                │   │           ├──► JwtService (badge HS256, secret JWT_SECRET)
                         │                │   │           ├──► RefreshTokenService ──► refresh_tokens
                         │                │   │           ├──► VerificationTokenService ──► verification_tokens
                         │                │   │           ├──► PasswordResetTokenService ──► password_reset_tokens
                         │                │   │           └──► EmailService ──► SMTP Gmail (emails + liens magiques)
                         │                │   └──► Google OAuth2 (tiers de confiance)
                         │                └──► JwtAuthenticationFilter (videur : signature + existence en base)
                         │
                         └──► badge signé → payment, notification utilisent le MÊME JWT_SECRET ✚
```

---

## 12. Endpoints (API REST)

| Méthode | Path | Auth | Description |
|---|---|---|---|
| POST | `/api/v1/auth/register` | public | Créer un compte + email de vérification |
| POST | `/api/v1/auth/login` | public | Se connecter → `accessToken` + `refreshToken` |
| POST | `/api/v1/auth/refresh` | public (refresh token) | Échanger le refresh token → nouveau access token |
| POST | `/api/v1/auth/logout` | public (refresh token) | Révoquer le refresh token |
| GET | `/api/v1/auth/verify?token=...` | public | Activer le compte (lien de l'email) |
| POST | `/api/v1/auth/forgot-password` | public | Envoyer le lien de reset (ne révèle rien) |
| POST | `/api/v1/auth/change-password` | **JWT** | Changer son mot de passe (ancien requis) |
| POST | `/api/v1/auth/resend-verification` | public | Renvoyer l'email de vérification |
| GET | `/api/v1/users/me` | **JWT** | Bouchon "je suis connecté" (rôle serveur test) |
| GET | `/oauth2/authorization/google` | public | Lancer la connexion Google |
| GET | `/login/oauth2/code/google` | callback Google | Retour de Google → redirection frontend |

**Codes HTTP** : 200 OK · 400 erreur métier (email déjà pris, token expiré...) · 401 non connecté / badge invalide · 500 erreur interne. Les erreurs passent par `RuntimeException` → réponse JSON via le handler global (à harmoniser avec `GlobalExceptionHandler` de payment pour un vrai format uniforme).

**Exemples** :

```bash
# Inscription
curl -X POST http://localhost:8080/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"firstName":"Eya","lastName":"G","email":"eyagmail@gmail.com","password":"secret123"}'
```
```json
{ "id": 1, "email": "eyagmail@gmail.com", "message": "Registration successful. Please verify your email." }
```

```bash
# Connexion
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"eyagmail@gmail.com","password":"secret123"}'
```
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "refreshToken": "5f3b9a1c-8d2e-4f1a-9b3c-...",
  "tokenType": "Bearer",
  "expiresIn": 900
}
```

```bash
# Endpoint protégé
curl http://localhost:8080/api/v1/users/me \
  -H "Authorization: Bearer <accessToken>"
# → "Welcome authenticated user!"
```

---

## 13. Les tables de la base

Base `auth_db` (PostgreSQL port **5432**), gérée par Hibernate avec `ddl-auto: update` (les tables sont créées/mises à jour automatiquement).

### users
```sql
id BIGSERIAL PRIMARY KEY,
email VARCHAR(255) NOT NULL UNIQUE,      -- l'identifiant de connexion
password_hash VARCHAR(255) NOT NULL,     -- BCrypt ("" pour les comptes Google)
first_name VARCHAR(255) NOT NULL,
last_name  VARCHAR(255) NOT NULL,
role VARCHAR(20) NOT NULL,               -- USER | SELLER | ADMIN
enabled BOOLEAN NOT NULL,                -- email vérifié ?
provider VARCHAR(20) NOT NULL,           -- LOCAL | GOOGLE | GITHUB
provider_id VARCHAR(255),                -- l'id chez Google si OAuth
created_at TIMESTAMP NOT NULL,
updated_at TIMESTAMP NOT NULL
```

### verification_tokens
```sql
id BIGSERIAL PRIMARY KEY,
token VARCHAR(500) NOT NULL UNIQUE,      -- UUID, à usage unique
expiry_date TIMESTAMP NOT NULL,          -- +24h
user_id BIGINT NOT NULL UNIQUE REFERENCES users(id)
```

### refresh_tokens
```sql
id BIGSERIAL PRIMARY KEY,
token VARCHAR(500) NOT NULL UNIQUE,      -- UUID long (30 jours)
expiry_date TIMESTAMP NOT NULL,          -- +30 jours
revoked BOOLEAN NOT NULL,                -- false jusqu'au logout
user_id BIGINT NOT NULL REFERENCES users(id),
created_at TIMESTAMP NOT NULL
```

### password_reset_tokens
```sql
id BIGSERIAL PRIMARY KEY,
token VARCHAR(500) NOT NULL UNIQUE,      -- UUID, valable 30 min
expiry_date TIMESTAMP NOT NULL,
user_id BIGINT NOT NULL UNIQUE REFERENCES users(id)
```

**Rôles** : `USER` (client), `SELLER` (vendeur), `ADMIN` — déjà dans l'énum, injectés comme autorité `ROLE_USER` par le filtre à chaque requête. Les règles d'accès par rôle ne sont pas encore branchées (tout endpoint authentifié suffit pour l'instant).

---

## 14. Comment lancer le projet

### Prérequis
- JDK 21, Maven (wrapper inclus `./mvnw`), Docker Desktop.
- Un compte **Gmail** avec un **mot de passe d'application** (SMTP).
- Une app **Google OAuth2** (Client ID + Client Secret) pour la connexion Google.

### Étapes

1. **Infrastructure** (PostgreSQL + pgAdmin) :
   ```bash
   docker compose -f docker-compose.yml up -d
   ```
   → PostgreSQL sur `localhost:5432` (`auth_db`) · pgAdmin sur `http://localhost:5050` (admin@marketplace.com / admin123).

2. **Variables d'environnement** (le fichier `.env` existe déjà — il est **gitignoré**, on n'y met jamais de secrets sur GitHub) :
   ```bash
   GOOGLE_OAUTH_CLIENT_ID=xxxx.apps.googleusercontent.com
   GOOGLE_OAUTH_CLIENT_SECRET=xxxx
   MAIL_USERNAME=toncompte@gmail.com
   MAIL_PASSWORD=xxxx   # mot de passe d'application, PAS ton mot de passe Gmail
   JWT_SECRET=0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ123456789
   ```
   > `JWT_SECRET` doit être **le même** que celui de payment (les deux décodent en Base64 puis HS256).

3. **Lancer** :
   ```bash
   ./mvnw spring-boot:run
   ```
   → `http://localhost:8080`

4. **Tester la boucle complète** dans l'ordre :
   ```
   register ──► vérifier l'email (lien reçu dans la boîte mail)
          ──► login ──► users/me avec le badge ──► refresh ──► logout
   ```

---

## 15. Structure des fichiers et rôle de chacun

| Fichier | Rôle |
|---|---|
| `AuthApplication.java` | Point de départ ; `@SpringBootApplication` scanne `com.marketplace.auth` |
| `config/SecurityConfig.java` | Filtres : `/api/v1/auth/**`, `/oauth2/**`, `/login/**` publics, le reste exige un badge ; déclare `PasswordEncoder` (BCrypt) et le filtre JWT |
| `security/JwtService.java` | Fabrique/vérifie les JWT HS256 (`Decoders.BASE64.decode(secret)`, `subject`=email, expirations) |
| `security/JwtAuthenticationFilter.java` | Le videur : lit `Bearer ...`, vérifie signature + existence en base, remplit le `SecurityContext` |
| `security/OAuth2LoginSuccessHandler.java` | Après retour Google : trouve/crée l'utilisateur, fabrique les tokens, redirige vers `localhost:3000/oauth-success` |
| `controller/AuthController.java` | Les endpoints `/api/v1/auth/*` |
| `controller/UserController.java` | Bouchon protégé `/api/v1/users/me` |
| `dto/request/*` | Entrées : `RegisterRequest` (firstName/lastName/email/password), `LoginRequest`, `RefreshTokenRequest`, `LogoutRequest`, `ForgotPasswordRequest`, `ChangePasswordRequest`, `ResendVerificationRequest` |
| `dto/response/*` | Sorties : `LoginResponse`, `RefreshTokenResponse`, `RegisterResponse`... (Messages + tokens) |
| `entity/User.java` | Table `users` (email unique, hash, role, enabled, provider) |
| `entity/VerificationToken.java` | Table `verification_tokens`, `@OneToOne` vers User |
| `entity/RefreshToken.java` | Table `refresh_tokens`, `@ManyToOne` vers User, flag `revoked` |
| `entity/PasswordResetToken.java` | Table `password_reset_tokens`, `@OneToOne` vers User |
| `entity/Role.java` + `AuthProvider.java` | Énumérations restreintes (`USER/SELLER/ADMIN`, `LOCAL/GOOGLE/GITHUB`) |
| `repository/*` | Queries dérivées : `findByEmail`, `existsByEmail`, `findByToken`, `findByUser`... |
| `service/AuthService` + `AuthServiceImpl` | Le chef : register, login, refresh, logout, verify, forgot, change, resend |
| `service/VerificationTokenService` + Impl | Crée/vérifie les tokens de validation email (24h, usage unique) |
| `service/RefreshTokenService` + Impl | Crée/vérifie/révoque les refresh tokens (30 jours, flag revoked) |
| `service/PasswordResetTokenService` + Impl | Crée/supprime les tokens de reset (30 min, un par utilisateur) |
| `service/EmailService` + Impl | Emails HTML via SMTP Gmail (vérification + reset) |
| `application.yml` | Câblage : DB, JPA, mail SMTP, OAuth2 Google, JWT (secret + expirations), port 8080 |

---

## 16. Intégration future (merge avec payment + partenaires)

1. **Paquets** : chaque service garde `com.marketplace.<service>` → zéro collision au merge.
2. **Versions communes** : Boot 4.1.0 + Spring Cloud 2025.1.x partout.
3. **Secret JWT partagé** : `JWT_SECRET` identique dans auth, payment, notification — payment valide les badges émis ici (resource server, HS256, même décodage Base64).
4. **Ce dont se servent les autres services** : le `subject` du JWT (= l'email) est l'identité utilisateur. Payment lit `authentication.getName()` et l'enregistre comme `ownerEmail`.
5. **Ports** : auth=8080, payment=8082, Eureka=8761, Kafka=9092, postgres auth=5432 / payment=5433.
6. **À faire ensuite (liste propre)** :
   - Endpoint qui consomme le `password_reset_token` (le lien /reset-password existe dans l'email mais pas encore dans le code).
   - Un `GlobalExceptionHandler` uniforme (4xx/5xx en JSON propre) comme dans payment.
   - Brancher les règles par rôle (`hasRole("ADMIN")`, etc.).
   - Éviter les `System.out.println` et passer à un vrai logger (`slf4j`).