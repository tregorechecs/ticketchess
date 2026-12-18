# Ticket Chess — Manuel des commandes

Ce document décrit les commandes principales pour gérer le projet Ticket Chess. Pour l'installation, la configuration et le déploiement, voir aussi le [README](README.md). Pour la documentation utilisateur et opérationnelle, voir [la page d'accueil de la doc](src/main/doc/content/index.md).

## Prérequis

- **Java 25** (Temurin recommandé)
- **Maven 3.9+**

## Configuration locale

Copiez le modèle de configuration :

```bash
cp params.properties.example params.properties
```

Sous Windows (PowerShell) :

```powershell
Copy-Item params.properties.example params.properties
```

Pour le développement sans OAuth, définissez `testmode=true` dans `params.properties`. Ne versionnez jamais `params.properties`.

En production, placez la configuration hors du dépôt :

```bash
export CONFIG_DIR=/opt/ticketchess/config
```

Sous Windows (PowerShell) :

```powershell
$env:CONFIG_DIR = "C:\chemin\vers\config"
```

## 1. Tests

### Tests unitaires (sans intégration)

```bash
mvn test
```

### Suite complète (intégration Playwright)

```bash
mvn test -P integration
```

Équivalent à la chaîne d'intégration continue :

```bash
mvn clean verify -P integration
```

## 2. Exécution locale (développement)

Depuis la racine du dépôt, compilez les sources, puis lancez l'application
avec Jetty embarqué :

```bash
mvn compile exec:java
```

La phase `compile` reconstruit les classes Java et les templates JTE.
`exec:java` démarre ensuite la classe principale
`com.github.gcolin.app.Main`. L'application est accessible sur
[http://localhost:8080](http://localhost:8080) ; le port peut être modifié
avec la variable d'environnement `PORT`.

Après une modification du code, arrêtez l'application avec `Ctrl+C`, puis
relancez la même commande.

Avec `testmode=true` et sans OAuth, la connexion de test passe par `/auth-sim`.

## 3. Création des paquets

Les fichiers produits portent la version du `pom.xml` (p. ex. `1.0.0`).

### JAR auto-exécutable (Jetty embarqué)

```bash
mvn package -P pack
```

Produit `target/ticket-chess-*-fat.jar`. Lancement :

```bash
java -jar target/ticket-chess-*-fat.jar
```

Port par défaut : `8080` (modifiable au moyen de la variable d'environnement `PORT`).

### WAR pour Tomcat 11

```bash
mvn package -P war
```

Produit `target/ticket-chess-*.war` (sans Jetty — fourni par Tomcat).

Prérequis : **Tomcat 11** + **Java 25**. Déployer dans `webapps/`.

Configurez `params.properties` hors du WAR au moyen de `CONFIG_DIR` ou du répertoire de travail du processus Tomcat.

### Les deux formats de paquet

```bash
mvn package -P pack,war
```

## 4. Qualité de code

```bash
# Couverture de code
mvn clean test -P jacoco
```

## 5. PostgreSQL en local (Docker)

```bash
cd src/docker
docker compose up -d
```

Puis dans `params.properties` :

```properties
db.host=localhost:5432
db.name=ticketchess
db.user=ticket_user
db.pass=ticket_pass
db.type=postgres
```

Voir [src/docker/docker-compose.yml](src/docker/docker-compose.yml) pour les valeurs par défaut.

## 6. Exemple de déploiement en production sur un Raspberry Pi

Cet exemple déploie le JAR sur `pi@<hôte-integration>` (adresse IP ou nom DNS de votre serveur) dans
`/mnt/nvme/ticketchess`. Les secrets ne figurent ni dans les commandes ni
dans le fichier Docker Compose.

### Préparer le serveur

Connectez-vous avec une clé SSH chargée dans l'agent SSH. Ne transmettez
jamais de mot de passe ou de clé privée dans la ligne de commande.

```bash
ssh pi@<hôte-integration>
sudo install -d -o pi -g pi -m 750 /mnt/nvme/ticketchess
install -d -m 750 /mnt/nvme/ticketchess/config
install -d -m 750 /mnt/nvme/ticketchess/postgres-data
exit
```

### Construire et transférer le JAR

Depuis la racine du dépôt :

```bash
mvn clean verify -P integration
mvn package -P pack -DskipTests
scp target/ticket-chess-*-fat.jar \
  pi@<hôte-integration>:/mnt/nvme/ticketchess/ticket-chess.jar
```

### Configurer la production

Créez directement le fichier de configuration sur le serveur :

```bash
ssh pi@<hôte-integration>
nano /mnt/nvme/ticketchess/config/params.properties
chmod 600 /mnt/nvme/ticketchess/config/params.properties
```

Exemple de structure, sans valeur secrète :

```properties
testmode=false
baseurl=https://echecs.example.org
source.url=https://github.com/tregorechecs/ticketchess

oauth.clientId=<identifiant à renseigner sur le serveur>
oauth.clientSecret=<secret à renseigner sur le serveur>
oauth.authorizationUrl=https://auth.example.org/oauth/authorize
oauth.tokenUrl=https://auth.example.org/oauth/token
# Déconnexion IdP : dérivée automatiquement en …/oauth/logout si l’URL se termine par /authorize
#oauth.logoutUrl=https://auth.example.org/oauth/logout

jwt.key=<clé aléatoire d'au moins 32 caractères>

stripe.public=<clé publique à renseigner sur le serveur>
stripe.secret=<clé secrète à renseigner sur le serveur>
stripe.simuled=false

db.host=postgres:5432
db.name=<nom de la base>
db.user=<utilisateur de la base>
db.pass=<mot de passe à renseigner sur le serveur>
db.type=postgres
```

Le nom de la base, l'utilisateur et le mot de passe doivent correspondre aux
variables définies dans le fichier `.env`.

Remplacez les valeurs entre chevrons uniquement sur le serveur. Ne copiez
jamais le fichier de production dans le dépôt Git, un journal de terminal ou
une demande d'intégration.

### Créer le fichier d'environnement Docker Compose

Créez `/mnt/nvme/ticketchess/.env` directement sur le serveur :

```bash
ssh pi@<hôte-integration>
nano /mnt/nvme/ticketchess/.env
chmod 600 /mnt/nvme/ticketchess/.env
```

Structure attendue, sans valeur secrète :

```dotenv
POSTGRES_DB=<nom de la base>
POSTGRES_USER=<utilisateur de la base>
POSTGRES_PASSWORD=<mot de passe à renseigner sur le serveur>
```

### Créer le fichier Docker Compose

Créez `/mnt/nvme/ticketchess/docker-compose.yml` :

```yaml
services:
  app:
    image: eclipse-temurin:25-jre
    restart: unless-stopped
    working_dir: /app
    command: ["java", "-jar", "/app/ticket-chess.jar"]
    environment:
      CONFIG_DIR: /config
      PORT: "8080"
    volumes:
      - ./ticket-chess.jar:/app/ticket-chess.jar:ro
      - ./config:/config
    ports:
      - "127.0.0.1:8080:8080"
    depends_on:
      postgres:
        condition: service_healthy

  postgres:
    image: postgres:16-alpine
    restart: unless-stopped
    environment:
      POSTGRES_DB: ${POSTGRES_DB:?variable manquante}
      POSTGRES_USER: ${POSTGRES_USER:?variable manquante}
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD:?variable manquante}
    volumes:
      - ./postgres-data:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U $$POSTGRES_USER -d $$POSTGRES_DB"]
      interval: 10s
      timeout: 5s
      retries: 5
```

### Démarrer l'application

```bash
ssh pi@<hôte-integration> \
  "cd /mnt/nvme/ticketchess && \
   docker compose pull && \
   docker compose up -d && \
   docker compose ps"
```

Placez un proxy inverse HTTPS (Caddy, Nginx ou Apache) devant le port `8080`.
Le port applicatif ne doit pas être exposé directement sur Internet.

### Mettre à jour l'application

```bash
scp target/ticket-chess-*-fat.jar \
  pi@<hôte-integration>:/mnt/nvme/ticketchess/ticket-chess.jar.new
ssh pi@<hôte-integration> \
  "mv /mnt/nvme/ticketchess/ticket-chess.jar.new /mnt/nvme/ticketchess/ticket-chess.jar && \
   cd /mnt/nvme/ticketchess && \
   docker compose up -d --force-recreate app"
```

Vérifiez enfin les journaux :

```bash
ssh pi@<hôte-integration> \
  "cd /mnt/nvme/ticketchess && docker compose logs --tail=100 app"
```

## 7. Documentation MkDocs

Depuis `src/main/doc` :

```bash
pip install mkdocs
mkdocs serve
mkdocs build --strict
```

Voir [src/main/doc/README_MKDOCS.md](src/main/doc/README_MKDOCS.md).

---

## Notes

- Outil de compilation : **Maven**
- Version Java cible : **25**
- Injection de dépendances **manuelle** : `AppContext` (instance unique de l'application), `RequestContext` (par requête) ; les API Jersey lisent ces contextes directement (pas de HK2 / `@Inject`)
- Profils Maven : `integration`, `pack`, `war`, `jacoco`
- **Plugins** (`FeatureModule`, package `com.github.gcolin.platform.plugin`) : l'application reste un seul module Maven / un seul JAR. Chaque fonctionnalité (`email`, `events`, `membership`, `payments`, `custom-player`, `player-index`, `desk`) est un `FeatureModule` déclaré dans `META-INF/services/com.github.gcolin.platform.plugin.FeatureModule` et enregistré par `PluginRegistry`. `TicketChessApplication` (déclarée dans `web.xml` via `jakarta.ws.rs.Application`) enregistre le cœur (auth, accueil, admin, organisations) puis les ressources Jersey de chaque module. Tous les modules sont chargés dans le processus ; l'accès est ensuite restreint **par organisation** : `settings_json` accepte `"plugins": ["events", "payments", ...]` (éditable dans *Organisations → Fonctionnalités*). Sans liste `plugins`, elle est déduite de `feature.events` / `feature.memberships` / `feature.payments` (les autres plugins restent actifs). `OrgFeatureFilter` bloque les chemins (`pathPrefixes()`) des plugins désactivés. Pour ajouter un plugin : créer une classe `FeatureModule`, la lister dans le fichier `META-INF/services` et dans `PluginRegistry`, puis ajouter la clé `plugin.<id>` dans `messages*.properties`.