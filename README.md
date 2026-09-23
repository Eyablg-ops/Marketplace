# Payment Microservice

Microservice de **paiement** de la marketplace (Stripe + Kafka).

> **Ta part** : auth + payment · **Partenaire** : discovery (Eureka) + notification (consomme les événements payment).

---

## Sommaire

1. [Qu'est-ce qu'on construit ?](#1-quest-ce-quon-construit)
2. [La stack](#2-la-stack)
3. [Architecture en couches](#3-architecture-en-couches)
4. [Les concepts clés à connaître](#4-les-concepts-clés-à-connaître)
5. [Le flux de paiement expliqué en détail](#5-le-flux-de-paiement-expliqué-en-détail)
6. [Le flux de remboursement](#6-le-flux-de-remboursement)
7. [Schéma d'ensemble](#7-schéma-densemble)
8. [Endpoints (API REST)](#8-endpoints-api-rest)
9. [Les statuts du paiement](#9-les-statuts-du-paiement)
10. [Comment lancer le projet](#10-comment-lancer-le-projet)
11. [Structure des fichiers et rôle de chacun](#11-structure-des-fichiers-et-rôle-de-chacun)
12. [Intégration future (merge avec auth + partenaires)](#12-intégration-future-merge-avec-auth--partenaires)

---

## 1. Qu'est-ce qu'on construit ?

Un **microservice payment** = un petit programme qui tourne en permanence sur le port **8082** et qui attend qu'on lui demande de gérer des paiements.

Pense à un **restaurant** :

| Microservice | Resto | Rôle |
|---|---|---|
| **Frontend** | le client | mange, clique "Pay" |
| **Controller** | le serveur | reçoit les commandes (requêtes HTTP) |
| **Service** | le chef | prend les décisions (la logique métier) |
| **Repository** | le stock | range/sort les ingrédients (requêtes SQL) |
| **Database** | le frigo | stocke les choses (les lignes de paiement) |
| **Stripe** | le traiteur externe | fait le débit de la carte pour nous |
| **Kafka** | la boîte aux lettres centrale | prévient les autres services |

Le frontend et le backend sont **deux programmes séparés**. Ils communiquent uniquement par **requêtes HTTP** (le "pont").

---

## 2. La stack

| Concern | Technologie | Pourquoi |
|---|---|---|
| Runtime | Java 21 + Spring Boot 4.1.0 | identique à `auth` |
| API | Spring MVC REST (`@RestController`) | les endpoints |
| Base de données | PostgreSQL (port **5433**) | `payment_db`, distincte de celle d'auth |
| Persistance | Spring Data JPA + Hibernate | requêtes sans écrire de SQL |
| Sécurité | Spring Security OAuth2 **resource server** (JWT HS256) | valide le token émis par `auth` |
| Paiement | **Stripe** (`stripe-java` 33.x) + webhooks | charge et rembourse les cartes |
| Messagerie | **Kafka** via Spring Cloud Stream (`StreamBridge`) | publie les événements `payment-events` |
| Discovery | **Eureka** (client) | le service s'enregistre dans l'annuaire géré par le partenaire |
| Build | **Maven** (`pom.xml`) | compilation + dépendances + packaging |

**Versions critiques (ne pas mélanger)** : Spring Boot 4.1.0 exige Spring Cloud **2025.1.x** (Oakwood). Spring Cloud 2025.0 (Northfields) est fait pour Boot 3.5 et **crashera au démarrage**.

---

## 3. Architecture en couches

On organise le code en couches où **chacune a UN seul métier** :

```
Requête HTTP
    │
    ▼
SecurityConfig ──► filtre : JWT valide ? (sinon 401)
    │
    ▼
PaymentController ──► reçoit le JSON, lit l'email du token, délègue
    │
    ▼
PaymentService (interface = le contrat)
    │
    ▼
PaymentServiceImpl (le chef : logique + orchestration)
    ├──► PaymentRepository ──► base de données
    ├──► StripePaymentGateway ──► Stripe (créer/rembourser)
    └──► PaymentEventPublisher ──► Kafka ──► notification (partenaire)

Toute exception ──► GlobalExceptionHandler ──► belle réponse JSON 4xx/5xx
```

**Règles d'or** :
- Le **Controller est mince** (que de l'aiguillage, ~5 lignes par méthode).
- Le **Service est le chef** (toute la logique métier).
- Le **Repository** ne fait que des queries.
- **StripePaymentGateway est le SEUL** fichier qui parle à Stripe (si on change de provider, on ne modifie que lui).

---

## 4. Les concepts clés à connaître

### Le JWT (le "badge")

- Le client se connecte sur **auth** → auth fabrique un **JWT** = un document signé avec une **clé secrète partagée**.
- Dedans, les **claims** : `subject` = l'**email**, date d'expiration... et une **signature**.
- Le frontend le garde et l'envoie dans **chaque** requête : `Authorization: Bearer eyJhbGciOiJIUzI1NiJ9...`
- Payment **vérifie la signature** avec le même secret (dans `SecurityConfig`) → si elle est bonne, le badge est authentique et on lit l'email.
- C'est **stateless** : pas de session, pas de base de tokens. Le badge prouve tout.
- `authentication.getName()` dans un controller = l'email du badge.

### PaymentIntent ("intention de paiement")

- Un objet **créé côté Stripe** qui représente "une charge de X centimes va être tentée".
- Ne débite rien tout seul : il est là pour être confirmé ensuite.
- Il a un **id** (`pi_3OaXy...`) et un **clientSecret** (`pi_3OaXy..._secret_...`).

### clientSecret (le laissez-passer)

- Le seul objet qu'on renvoie au frontend.
- Il permet au **frontend** de confirmer le PaymentIntent avec la carte du client, **directement auprès de Stripe**.
- Conséquence de sécurité : **le numéro de carte ne passe JAMAIS par nos serveurs**.

### Webhook (Stripe appelle ton backend)

- Après le débit, Stripe nous **appelle** (l'inverse du sens habituel) : `POST /api/v1/payments/webhook`.
- Prouvé par une signature (`Stripe-Signature`) vérifiée avec `stripe.webhook-secret` → un hacker ne peut pas prétendre "il a payé".
- C'est la **seule source de vérité** du statut final : on ne fait JAMAIS confiance au frontend pour ça.
- Répondre `200 OK` = "bien reçu". Sinon Stripe **réessaie**.

### Kafka (la boîte aux lettres centrale)

- **Problème** : quand un paiement réussit, le service notification (partenaire) doit le savoir pour envoyer un email.
- **Pas de polling** (lourd) ni d'appel HTTP direct (couplage fort + message perdu si le service est éteint).
- **Kafka** = un serveur central (broker). Payment **publie** des messages dans un dossier nommé **topic** `payment-events`. Le service notification **s'abonne** et lit. Ils ne se connaissent pas.
- Les messages **restent** dans le topic : si le consommateur est éteint, il rattrape tout à son retour. Aucun message perdu.

```
Payment (producer) ──► TOPIC "payment-events" ──► Notification (consumer)
               msg: { type: PAYMENT_SUCCEEDED, paymentId, orderId, amountCents, ... }
```

### Eureka (l'annuaire, géré par le partenaire)

- Les services **s'enregistrent** dans Eureka (port 8761) avec leur nom (`PAYMENT`) et leur adresse.
- `eureka.client.service-url.defaultZone` → où est l'annuaire.

---

## 5. Le flux de paiement expliqué en détail

Exemple concret : le client achète un **T-shirt** → `orderId = 10`, `amountCents = 5000` (=$50.00), `currency = "USD"`. Le client est déjà connecté (il a son badge JWT).

### Partie A — la création du chargement (synchrone, < 1 seconde)

```
[1]  Le client clique "Pay"
     Le navigateur envoie :
     POST /api/v1/payments
     Authorization: Bearer <le badge JWT>
     { "orderId": 10, "amountCents": 5000, "currency": "USD" }
         │
         ▼
[2]  CONTROLLER (PaymentController.create)
     - SecurityConfig vérifie le badge (sinon 401)
     - @RequestBody transforme le JSON en objet Java CreatePaymentRequest
     - @Valid valide (montant ≥ 1, currency sur 3 lettres...)
     - appelE paymentService.createPayment(request, "eya@gmail.com")
     L'email vient du TOKEN, jamais du client.
         │
         ▼
[3]  SERVICE (PaymentServiceImpl.createPayment)
     - construit l'objet Payment EN MÉMOIRE :
       ownerEmail=eya@gmail.com, orderId=10, amountCents=5000,
       currency=USD, status=PENDING, provider=STRIPE
     - paymentRepository.save(...)  →  INSERT en base
       => une ligne PENDING existe maintenant :
       | id | ownerEmail    | orderId | amount | currency | status  | pi_id |
       | 1  | eya@gmail.com | 10      | 5000   | USD      | PENDING | null  |
         │
         ▼
[4]  SERVICE → StripePaymentGateway.createPaymentIntent(payment)
     → appelle l'API de Stripe (https://api.stripe.com) avec
       { amount: 5000, currency: "usd", metadata: {...} }
     Stripe renvoie : id = "pi_3OaXyZ..."  et  clientSecret = "pi_3OaXyZ..._secret_abc..."
         │
         ▼
[5]  SERVICE met à jour la ligne :
     status = PROCESSING, stripePaymentIntentId = "pi_3OaXyZ..."
     paymentRepository.save(...)  →  UPDATE en base
         │
         ▼
[6]  RÉPONSE au frontend :
     200 OK { paymentId: 1, clientSecret: "pi_3OaXyZ..._secret_abc...", status: PROCESSING }
```

### Partie B — le frontend et la carte (toujours pas notre backend)

```
[7]  Le frontend reçoit le clientSecret
     → affiche le formulaire de carte STRIPE (Payment Element)
         │
         ▼
[8]  Le client tape sa carte et confirme
     → le JavaScript envoie { clientSecret + carte } DIRECTEMENT à Stripe
     → la carte ne passe JAMAIS par nos serveurs
         │
         ▼
[9]  Stripe débite la carte (50.00 USD)
     → terminé côté Stripe... mais notre backend ne sait encore RIEN.
```

### Partie C — la confirmation asynchrone : le webhook

```
[10] Quelques secondes plus tard, Stripe appelle NOTRE backend :
     POST /api/v1/payments/webhook
     header : Stripe-Signature: t=1700...,v1=...
     body : { "type": "payment_intent.succeeded",
              "data": { "object": { "id": "pi_3OaXyZ..." } } }
         │
         ▼
[11] StripeWebhookService
     - vérifie la SIGNATURE avec stripe.webhook-secret
       (si invalide → WebhookSignatureException → 400)
     - reconnaît le type d'événement (succeeded / payment_failed / canceled / refunded)
         │
         ▼
[12] SERVICE : markSucceeded("pi_3OaXyZ...")
     - paymentRepository.findByStripePaymentIntentId("pi_3OaXyZ...")
       → retrouve LA ligne du T-shirt
     - garde-fou d'IDEMPOTENCE : si déjà SUCCEEDED → on ne fait rien
       (Stripe peut rejouer un webhook ; on ne doit pas publier 2 fois l'événement)
     - status = SUCCEEDED  →  UPDATE en base
         │
         ▼
[13] PaymentEventPublisher.publish(PAYMENT_SUCCEEDED, payment)
     → message publié dans Kafka, topic "payment-events"
     → le service notification (partenaire) l'envoie l'email :
       "Votre paiement de 50 USD a réussi"
```

**Résumé du flux** :

```
 FRONTEND              PAYMENT SERVICE              STRIPE               KAFKA              NOTIFICATION
    │ POST /payments ──────────▶  │                         │
    │ {orderId:10,$50}           │ INSERT PENDING ─────────┼─▶ create PaymentIntent
    │                            │ UPDATE PROCESSING       │
    │ ◀───── clientSecret ───────│                         │
    │                            │                         │
    │─── formulaire carte ──────▶│  (charge directe)       │
    │  confirm ──────────────────┼────────────────────────▶│ débit 50 USD
    │                            │    (quelques secondes)  │
    │                            │ ◀──── webhook OK ───────│
    │                            │ UPDATE SUCCEEDED ───────▶│
    │                            │   publie → ────────────▶│─────────▶ │ email
```

---

## 6. Le flux de remboursement

```
POST /api/v1/payments/{id}/refund   (JWT : l'email du token = owner)
    │
    ├─ 1) findOwned : le paiement existe ET appartient à l'utilisateur (sinon 400/404)
    ├─ 2) le statut doit être SUCCEEDED (sinon PaymentException → 400)
    ├─ 3) on INSERT une ligne Refund en PENDING  →  c'est la trace d'audit
    ├─ 4) StripePaymentGateway.createRefund → Stripe rembourse (total ou partiel)
    ├─ 5) Refund → SUCCEEDED (avec le re_... reçu de Stripe)
    ├─ 6) Payment → REFUNDED si total, PARTIALLY_REFUNDED sinon
    └─ 7) événement PAYMENT_REFUNDED → Kafka → notification "remboursement effectué"
```

---

## 7. Schéma d'ensemble

```
                            ┌─────────────── VOUS ────────────────┐
 Browser ──(JWT)──► PaymentController ──► PaymentService ──► PaymentRepository ──► PostgreSQL(5433)
                            │      │              │
                            │      │              ├──► StripePaymentGateway ──► STRIPE
                            │      │              │
                            │      │              └──► PaymentEventPublisher ──► Kafka(9092)
                            │      └──► StripeWebhookService ◄────────────── Stripe (webhook)
                            │
                            ├──► Eureka (s'enregistre comme PAYMENT)      partenaire
                            └──► payment-events ──► Notification ✔        partenaire
```

---

## 8. Endpoints (API REST)

| Méthode | Path | Auth | Description |
|---|---|---|---|
| POST | `/api/v1/payments` | JWT | Créer un chargement → renvoie `clientSecret` |
| GET | `/api/v1/payments` | JWT | Lister mes paiements |
| GET | `/api/v1/payments/{paymentId}` | JWT | Détail d'un paiement (owner uniquement) |
| POST | `/api/v1/payments/{paymentId}/refund` | JWT | Remboursement total ou partiel |
| POST | `/api/v1/payments/webhook` | Signature Stripe | Stripe appelle ici (événements) |
| GET | `/actuator/health` | public | Sonde de santé pour Eureka |

**Codes HTTP** : 200 OK · 400 requête invalide (validation, logique métier, mauvaise signature webhook) · 401 non connecté · 404 introuvable · 500 erreur interne (masquée au client).

**Exemple de création** :
```bash
curl -X POST http://localhost:8082/api/v1/payments \
  -H "Authorization: Bearer <JWT_DU_LOGIN_AUTH>" \
  -H "Content-Type: application/json" \
  -d '{"orderId":10,"amountCents":5000,"currency":"USD"}'
```
Réponse :
```json
{
  "paymentId": 1,
  "stripePaymentIntentId": "pi_3OaXyZ...",
  "clientSecret": "pi_3OaXyZ..._secret_abc...",
  "status": "PROCESSING"
}
```

---

## 9. Les statuts du paiement

```
PENDING ──► PROCESSING ──► SUCCEEDED       (webhook payment_intent.succeeded)
                       ├─► FAILED           (webhook payment_intent.payment_failed)
                       └─► CANCELED         (webhook payment_intent.canceled)

          SUCCEEDED ──► REFUNDED / PARTIALLY_REFUNDED
```

Règles métier encodées dans `PaymentServiceImpl` :
- On ne peut **rembourser** que si `SUCCEEDED`.
- Les `mark...` sont **idempotentes** : un webhook rejoué ne change rien et ne re-publie pas.

---

## 10. Comment lancer le projet

### Prérequis
- JDK 21, Maven (wrapper inclus `./mvnw`), Docker Desktop.
- Un compte Stripe en **mode test** (clés `sk_test_...`).

### Étapes

1. **Infrastructure** (PostgreSQL payment + Kafka) :
   ```bash
   docker compose -f docker-compose.payment.yml up -d
   ```

2. **Variables d'environnement** (copier `.env.example` → `.env` et remplir) :
   ```bash
   STRIPE_API_KEY=sk_test_...
   STRIPE_WEBHOOK_SECRET=whsec_...
   JWT_SECRET=0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ123456789
   KAFKA_BOOTSTRAP_SERVERS=localhost:9092
   EUREKA_SERVER_URL=http://localhost:8761/eureka
   ```
   Puis `export $(grep -v '^#' .env | xargs)` (ou `source .env` selon ton shell).

3. **Lancer** :
   ```bash
   ./mvnw spring-boot:run
   ```
   → `http://localhost:8082`

4. **Webhooks en local** (Stripe CLI) — dans un 2e terminal :
   ```bash
   stripe listen --forward-to localhost:8082/api/v1/payments/webhook
   ```
   La CLI affiche ton `whsec_...` à mettre dans `.env`.

> **Note** : Eureka (discovery) doit tourner pour que le service s'enregistre ; sinon, il démarre quand même avec un warning.

---

## 11. Structure des fichiers et rôle de chacun

| Fichier | Rôle |
|---|---|
| `PaymentApplication.java` | Point de départ ; `@SpringBootApplication` scanne `com.marketplace.payment` |
| `config/SecurityConfig.java` | Filtres de sécurité : `/webhook` + `/actuator/health` publics, le reste exige un JWT valide ; déclare le `JwtDecoder` HS256 |
| `config/StripeConfig.java` | Fabrique le bean `StripeClient` avec la clé API |
| `controller/PaymentController.java` | Les endpoints REST ; prend l'email depuis le token (`authentication.getName()`) |
| `dto/request/CreatePaymentRequest` | Entrée : `orderId`, `amountCents`, `currency`, `paymentMethod` (pas de userId : identité = token) |
| `dto/request/RefundRequest` | Entrée : `amountCents` (null = total) et `reason` |
| `dto/response/PaymentIntentResponse` | Sortie du POST (avec `clientSecret`) |
| `dto/response/PaymentResponse` | Sortie des GET |
| `dto/response/RefundResponse` | Sortie du remboursement |
| `entity/Payment.java` | Table `payments` + `@PrePersist`/`@PreUpdate` pour les dates automatiques |
| `entity/Refund.java` | Table `refunds`, relation `@ManyToOne` vers Payment (`payment_id`) |
| `enums/*` | Files fermées de valeurs : `PaymentProvider`, `PaymentStatus`, `RefundStatus` |
| `event/PaymentEvent` + `PaymentEventType` | Le message JSON publié dans Kafka |
| `repository/PaymentRepository` | Queries dérivées : `findByStripePaymentIntentId`, `findByOwnerEmail` |
| `repository/RefundRepository` | Queries sur les remboursements |
| `service/PaymentService` | L'interface = le contrat |
| `service/PaymentServiceImpl` | La logique métier (créer, lire, rembourser, les `mark...`) |
| `service/StripePaymentGateway` | **Seul** fichier qui parle à l'API Stripe |
| `service/StripeWebhookService` | Vérifie la signature et route les événements Stripe |
| `service/PaymentEventPublisher` | `streamBridge.send("paymentEvents-out-0", event)` |
| `exception/*` | Types d'erreurs + `GlobalExceptionHandler` (fourre-tout → JSON propre) |
| `application.yml` | Câblage : DB, Kafka, Eureka, JWT, Stripe, port 8082 |

---

## 12. Intégration future (merge avec auth + partenaires)

1. **Paquets** : chaque service garde `com.marketplace.<service>` → zéro collision au merge.
2. **Versions communes** : Boot 4.1.0 + Spring Cloud 2025.1.2 partout (le discovery du partenaire DOIT être sur ce train).
3. **Secret JWT partagé** : `JWT_SECRET` identique dans auth, payment, notification.
4. **Un seul Kafka** : payment produit sur `payment-events`, notification consomme le même topic.
5. **Ports** : auth=8080, payment=8082, eureka=8761, kafka=9092, postgres auth=5432 / payment=5433.
6. **Brancher les webhooks en prod** : une seule fois le déploiement Stripe est exposé publiquement.

**Montants** : stockés/transmis en **centimes entiers** (`amountCents`, `Long`). Jamais de flottant pour l'argent.