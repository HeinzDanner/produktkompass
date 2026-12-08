# Entwicklung, CI und Betrieb

Teil der Projektdokumentation von ProduktKompass. Überblick, Schnellstart und technische Schwerpunkte stehen in der [README](../README.md).

## Entwicklungsprofile

- `local`: Standardprofil, verbindet sich mit einer lokal installierten
  PostgreSQL-Datenbank (siehe unten für die Einrichtung)
- `docker`: PostgreSQL-Setup für Container-basierte lokale Entwicklung
  (z. B. für einen Rechner ohne lokale PostgreSQL-Installation)
- `prod`: Muss bei einem echten Produktivbetrieb zusätzlich aktiviert werden
  (z. B. `SPRING_PROFILES_ACTIVE=docker,prod`). Dadurch werden die
  Demo-Zugänge (`admin`/`admin123`, `max`/`pw`) **nicht** angelegt.

Automatisierte Tests laufen unabhängig davon immer gegen eine isolierte
H2-In-Memory-Datenbank (`src/test/resources/application-local.yml`), damit
sie ohne lokale PostgreSQL-Installation und ohne gegenseitige Beeinflussung
funktionieren.

## Lokale Entwicklung mit PostgreSQL

Voraussetzung: Eine lokal laufende PostgreSQL-Instanz (z. B. Version 16+).

1. Rolle und Datenbank einmalig anlegen (als PostgreSQL-Superuser, z. B. `postgres`):

```sql
CREATE ROLE produktkompass LOGIN PASSWORD 'produktkompass_local_pw';
CREATE DATABASE produktkompass OWNER produktkompass;
GRANT ALL PRIVILEGES ON DATABASE produktkompass TO produktkompass;
```

2. App starten (Standardprofil `local`):

```bash
./mvnw spring-boot:run
```

Flyway führt beim Start automatisch alle Migrationen aus `src/main/resources/db/migration`
gegen die Datenbank `produktkompass` aus und legt Demo-Daten an (außerhalb des `prod`-Profils).

Falls andere Zugangsdaten verwendet werden sollen, können `spring.datasource.username`
und `spring.datasource.password` in `src/main/resources/application-local.yml`
angepasst werden (oder per Umgebungsvariable überschrieben werden).

## PostgreSQL mit Docker Compose

Alternative, falls keine lokale PostgreSQL-Installation vorhanden ist:

Starte für die Host-Entwicklung ausschließlich den Datenbankdienst und anschließend
die App mit dem Standardprofil `local`, wie unter
[Lokal ausprobieren](../README.md#lokal-starten) beschrieben. Das Profil `docker`
verwendet den Hostnamen `postgres` innerhalb des Compose-Netzwerks und eignet
sich nicht unverändert für eine auf dem Host gestartete Anwendung.

## Zugriff

- App: http://localhost:8082 (lokal) bzw. http://localhost:8080 (Docker-Profil)
- PostgreSQL: localhost:5432

## Standardlogin

- Benutzer: `admin`
- Passwort: `admin123`
- Gilt nur, solange das Profil `prod` **nicht** aktiv ist (siehe oben).

## Continuous Integration und SonarQube Cloud

Der Workflow `.github/workflows/build.yml` läuft bei jedem Push auf `main` und
bei Pull Requests. Er baut das Projekt mit Java 21, führt `./mvnw -B verify` aus
und erzeugt dabei mit JaCoCo den Coverage-Bericht
`target/site/jacoco/jacoco.xml`. Anschließend analysiert das
`sonar-maven-plugin` den Code samt Coverage in SonarQube Cloud. Organisation und
Projekt-Key stehen in den Properties der `pom.xml`.

Einmalige Einrichtung:

1. In SonarQube Cloud unter *Administration → Analysis Method* die
   *Automatic Analysis* deaktivieren; beide Verfahren dürfen nicht parallel laufen.
2. In SonarQube Cloud ein Analyse-Token erzeugen und in GitHub unter
   *Settings → Secrets and variables → Actions* als Repository-Secret
   `SONAR_TOKEN` hinterlegen. Das Token gehört nie in Code, Commits oder Logs.

Pull Requests aus Forks erhalten keine Secrets; für sie laufen nur Build und
Tests, die Sonar-Analyse wird übersprungen.

Den Coverage-Bericht lokal erzeugen:

```powershell
.\mvnw.cmd verify
```

Der HTML-Bericht liegt danach unter `target\site\jacoco\index.html`.

## Produktivbetrieb (`prod`-Profil)

Das Profil `application-prod.yml` ist für einen echten Serverbetrieb hinter
einem Reverse Proxy (z. B. nginx, Traefik) gedacht, der TLS terminiert:

- `server.forward-headers-strategy: framework` sorgt dafür, dass die von dem
  Proxy gesetzten `X-Forwarded-*`-Header korrekt ausgewertet werden.
- Session-Cookies werden mit `Secure`, `HttpOnly` und `SameSite=Lax` gesetzt,
  damit sie nur über HTTPS und nicht per JavaScript ausgelesen werden können.
- Die Datenbankverbindung wird ausschließlich über Umgebungsvariablen
  konfiguriert: `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`,
  `SPRING_DATASOURCE_PASSWORD`.
- `ddl-auto: validate` – das Schema wird ausschließlich von Flyway verwaltet,
  Hibernate darf es im Produktivbetrieb nicht selbst verändern.
- Demo-Zugänge (`admin`/`admin123`, `max`/`pw`) werden nicht angelegt.

Aktivierung zusätzlich zu einem Datenbankprofil, z. B.:

```bash
SPRING_PROFILES_ACTIVE=docker,prod \
SPRING_DATASOURCE_URL=jdbc:postgresql://<host>:5432/produktkompass \
SPRING_DATASOURCE_USERNAME=<user> \
SPRING_DATASOURCE_PASSWORD=<passwort> \
RECOVERY_BASE_URL=https://<öffentlicher-host> \
RECOVERY_MAIL_FROM=<absenderadresse> \
SMTP_HOST=<smtp-host> \
SMTP_USERNAME=<smtp-benutzer> \
SMTP_PASSWORD=<smtp-passwort> \
./mvnw spring-boot:run
```

**Wichtig:** Da Cookies mit `Secure` gesetzt werden, muss die App wirklich
hinter HTTPS erreichbar sein – über HTTP würde der Browser den Cookie sonst
verwerfen und Logins würden fehlschlagen.
