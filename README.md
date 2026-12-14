# ProduktKompass

[![Build](https://github.com/HeinzDanner/produktkompass/actions/workflows/build.yml/badge.svg)](https://github.com/HeinzDanner/produktkompass/actions/workflows/build.yml)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=HeinzDanner_produktkompass&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=HeinzDanner_produktkompass)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=HeinzDanner_produktkompass&metric=coverage)](https://sonarcloud.io/summary/new_code?id=HeinzDanner_produktkompass)

**Capstone-Projekt einer Java-Fortbildung · In Entwicklung · Geplanter Abschluss: 15. Januar 2027**

ProduktKompass ist eine Web-Anwendung, mit der Verbraucher Produkte, Marken und
Unternehmen nachschlagen und jede Angabe bis zu ihrer Quelle zurückverfolgen
können – sachlich und ohne moralische oder politische Bewertung.

<!-- Screenshot oder kurzes GIF nach dem Umbau der Oberfläche einfügen, z. B.:
![Produktkatalog mit Quellenangaben](docs/images/katalog.png) -->

## Worum es geht

Produktangaben im Netz sind oft nicht nachvollziehbar: Woher stammt eine Angabe,
wann wurde sie zuletzt geprüft, und heißt eine fehlende Allergenangabe wirklich
„frei von“? ProduktKompass zeigt zu jedem Produkt Marke, Unternehmen, Quellen mit
Prüfdatum und gekennzeichnete Alternativen. Community-Daten aus Open Food Facts
bleiben sichtbar von redaktionellen Angaben getrennt, und was nicht bekannt ist,
wird als **unbekannt** angezeigt.

## Funktionen

| Bereich | Umgesetzt |
|---|---|
| **Katalog** (öffentlich) | Suche mit Filtern; Gäste können Labels, Marken und Unternehmen wie in der Einkaufsliste bevorzugen oder ausschließen. Produktdetails mit Marken- und Unternehmensbezug, Quellen und Prüfdatum, redaktionelle und automatische Alternativen, Meldung fehlerhafter Daten |
| **Persönlicher Bereich** | Gemeinsamer Einstieg „Anmelden“ für Login und Registrierung; „Mein Konto“ `/account` (Benutzername in der Übersicht, E-Mail & Sicherheit, Händlerlisten, gespeicherte Sucheinstellungen mit Zurücksetzen); „Meine Sammlungen“ `/collections` mit Favoriten und eigenen Tags; Einkaufsliste, Passwort-Wiederherstellung per E-Mail, Passwort und bestätigte E-Mail-Adresse im Konto ändern |
| **Redaktion** | Produkte, Marken, Unternehmen, Kategorien und Quellen pflegen; Übersicht mit Kennzahlen, Produktliste mit Lücken- und Zuordnungsfiltern, gruppierter Produkteditor mit OFF-Referenz und „Speichern und nächstes“, Löschschutz für benutzte Stammdaten, Tabellenseiten für OFF-Labels (Sichtbarkeit in der Tag-Suche), OFF-Kategoriezuordnung und OFF-Marken (Zuordnung zu redaktionellen Marken), Marken mit Unternehmen, Bearbeitung von Meldungen, Rollen und Audit-Log |
| **Erweiterungen** (optional) | CSV-Import von Händlerkatalogen mit Händlerlisten-Export; Rezeptideen aus einer selbst betriebenen Mealie-Instanz |
| **REST-API** | `/api/v1` mit Seitenabfragen, Validierung, Rollen und CSRF-Schutz |

Unter `/cart` zeigt die kompakte linke Spalte „Meine Einkaufsliste (n)“ mit der Anzahl
unterschiedlicher Artikel. Bei Menge 1 entfernt der Mülleimer den Artikel, ab Menge 2
verringert Minus die Menge. Hauptaktion ist „Händlerliste erstellen“;
Rezeptideen erscheinen nur mit konfigurierter Mealie-Base-URL und Token,
„Gespeicherte Händlerlisten (n)“ nur bei vorhandenen eigenen Listen. Im leeren Zustand
werden diese Aktionen ausgeblendet. Alle Aktionen funktionieren auch ohne JavaScript.
URLs und technische Namen bleiben unverändert (`/cart`, `/account#einkaufslisten`);
der Händlerlisten-Export heißt `haendlerliste-<id>.csv`.

## Technische Schwerpunkte

Die folgenden Konzepte sind im Code umgesetzt und durch Tests abgesichert.
Jede Zeile verweist auf die Stelle im Code und den zugehörigen Test.

| Konzept | Umsetzung | Code | Abgesichert durch |
|---|---|---|---|
| **N+1-Abfragen vermeiden** | Eine Ergebnisseite lädt Marke, Unternehmen und Open-Food-Facts-Daten per `@EntityGraph` mit. Listen wie Kategorien, Quellen und Labels werden danach gezielt per `WHERE p.id IN :ids` nachgeladen. So bleibt das Blättern in der Datenbank statt im Speicher. | [`ProductRepository`](src/main/java/de/heinzdanner/produktkompass/product/ProductRepository.java) | `ProductSearchIntegrationTest`<br>`databaseFiltersBeforePaginationAndReturnsStableDistinctPages` |
| **Atomare Änderungen** | Fachänderung und Audit-Eintrag laufen in derselben Transaktion. Der Händlerkatalog-Import prüft erst die ganze Datei und ersetzt den Bestand dann in einer Transaktion: alles oder nichts. | [`AuditLogService`](src/main/java/de/heinzdanner/produktkompass/audit/AuditLogService.java), [`RetailerCatalogImportService`](src/main/java/de/heinzdanner/produktkompass/retailer/RetailerCatalogImportService.java) | `AuditLogIntegrationTest`<br>`catalogChangeAndAuditEntryRollBackTogether`<br>`RetailerShoppingListIntegrationTest`<br>`adminCanReplaceCatalogSnapshotWithNormalizedCsvAndInvalidImportPreservesOldSnapshot` |
| **Nebenläufigkeit** | Beim Einlösen eines Reset-Links wird der Benutzerdatensatz gesperrt (`@Lock(PESSIMISTIC_WRITE)`, also `SELECT … FOR UPDATE`). Zwei gleichzeitige Versuche können sich nicht überholen. | [`AppUserRepository`](src/main/java/de/heinzdanner/produktkompass/user/AppUserRepository.java), [`AccountRecoveryService`](src/main/java/de/heinzdanner/produktkompass/user/AccountRecoveryService.java) | `AccountRecoveryIntegrationTest`<br>`concurrentRedemptionsAllowOnlyOnePasswordChange` |
| **Idempotenz** | Das Herz wirkt wie ein Schalter, der Server kennt aber nur „hinzufügen“ und „entfernen“, kein „umkehren“. Ein veralteter zweiter Tab oder eine wiederholte Anfrage kann einen Favoriten deshalb nicht versehentlich umkehren. Dafür sorgen ein `Set` in der Entity und der zusammengesetzte Primärschlüssel `(user_id, product_id)`. | [`ProductWebController`](src/main/java/de/heinzdanner/produktkompass/web/ProductWebController.java), [`AppUser`](src/main/java/de/heinzdanner/produktkompass/user/AppUser.java), [`V7__add_user_favorites_table.sql`](src/main/resources/db/migration/V7__add_user_favorites_table.sql) | `FavoriteToggleIntegrationTest`<br>`ajaxAddsAndRemovesForTheAuthenticatedUserOnly` <!-- TODO: Test für zweimaliges Hinzufügen ergänzen und hier nennen --> |
| **Sicherer Passwort-Reset** | Token aus 32 Byte `SecureRandom`, gespeichert nur als SHA-256-Hash, 15 Minuten gültig und nur einmal einlösbar. Gleiche Antwort für bekannte und unbekannte Konten. Danach beendet eine Credential-Version alle älteren Sitzungen in Web und API. | [`AccountRecoveryService`](src/main/java/de/heinzdanner/produktkompass/user/AccountRecoveryService.java), [`CredentialVersionFilter`](src/main/java/de/heinzdanner/produktkompass/config/CredentialVersionFilter.java) | `AccountRecoveryIntegrationTest`<br>`verifiedAddressEnablesSingleUseResetAndRevokesWebAndApiSessions`<br>`publicRequestsAlwaysReturnSameResponseWithoutSendingMailForUnknownAccounts` |
| **Zwei Security-Filterketten** | `/api/**` antwortet API-gerecht mit 401 und HTTP Basic, die Weboberfläche leitet zur Login-Seite. Zustandsändernde Anfragen brauchen in beiden ein CSRF-Token. | [`SecurityConfig`](src/main/java/de/heinzdanner/produktkompass/config/SecurityConfig.java) | `RegistrationAndCsrfIntegrationTest`<br>`apiWritesRequireCsrfWithBasicAuthentication` |
| **Fremde Daten bleiben fremd** | Persönliche Daten wie Tags, Favoriten und Einkaufslisten werden immer zusammen mit dem angemeldeten Benutzer geladen, nie über die ID allein (Schutz vor IDOR). Fremde oder unbekannte Tag-IDs unter `/collections?tag=…` liefern einheitlich 404, damit nicht erkennbar ist, ob ein Tag existiert. | [`ProductSearch`](src/main/java/de/heinzdanner/produktkompass/product/ProductSearch.java), [`RetailerShoppingListController`](src/main/java/de/heinzdanner/produktkompass/retailer/RetailerShoppingListController.java), [`CollectionsController`](src/main/java/de/heinzdanner/produktkompass/web/CollectionsController.java) | `ProductSearchIntegrationTest`<br>`tagSearchIncludesTaggedBrandsAndProductsButNeverOtherOwnersTags`<br>`AccountAndCollectionsIntegrationTest` |
| **„Unbekannt“ ist nicht „frei von“** | Inhaltsstoffe haben den Status `CONTAINS`, `DOES_NOT_CONTAIN` oder `UNKNOWN` statt Ja/Nein. Open-Food-Facts-Daten werden getrennt von redaktionellen Angaben gespeichert und gekennzeichnet. | [`IngredientStatus`](src/main/java/de/heinzdanner/produktkompass/product/IngredientStatus.java), [`OpenFoodFactsData`](src/main/java/de/heinzdanner/produktkompass/product/OpenFoodFactsData.java) | `OpenFoodFactsProvenanceIntegrationTest`<br>`publicPagesAttributeCommunityDataAndDoNotSuggestMissingAllergensAreAbsent` |
| **Schutz vor Injection und offenen Weiterleitungen** | SQL nur mit Parametern; `%` und `_` in Suchtexten werden wörtlich gesucht; der CSV-Export entschärft Formel-Präfixe wie `=`, `+`, `-` und `@`. Nach einer Favoritenänderung ohne JavaScript geht es immer zu einem festen internen Ziel; Weiterleitungsziele aus Anfrageparametern werden nicht übernommen, offene Weiterleitungen sind damit ausgeschlossen. | [`ProductSearch`](src/main/java/de/heinzdanner/produktkompass/product/ProductSearch.java), [`RetailerShoppingListController`](src/main/java/de/heinzdanner/produktkompass/retailer/RetailerShoppingListController.java), [`ProductWebController`](src/main/java/de/heinzdanner/produktkompass/web/ProductWebController.java) | `ProductSearchIntegrationTest`<br>`textSearchIncludesCategoriesAndLabelsAndTreatsWildcardsLiterally`<br>`FavoriteToggleIntegrationTest`<br>`ignoresUntrustedRedirectTargetsAndUsesFixedInternalFallback` |

Dazu kommen Kontosperre nach fünf Fehlversuchen, Rate-Limits je IP-Adresse und
Aktion mit injizierter Uhr für zeitunabhängige Tests sowie sichere Cookies und
Proxy-Header im Profil `prod`. Details: [Sicherheit](docs/sicherheit.md).

## Architektur

```
Browser ────► Web-Controller (Thymeleaf) ──┐
                                           ├──► Service ──► Repository ──► PostgreSQL
API-Client ─► REST-Controller (/api/v1) ───┘
```

- **Spring-Boot-Monolith** mit einer Datenbank: Transaktionen über mehrere Tabellen
  bleiben einfach, und es gibt keine Netzwerkaufrufe zwischen Diensten.
- **Pakete nach Fachthemen** statt nach Technik: `product`, `user`, `cart`, `retailer`,
  `openfoodfacts`, `audit`, `report`, `usertag`, `recipe`. Eine spätere Aufteilung
  hätte ihre Grenzen damit schon.
- **Schichten:** Controller für HTTP, Services für Fachlogik und Transaktionen,
  Repositories für den Datenzugriff. Weboberfläche und REST-API nutzen dieselben Services.
- **Datenzugriff:** Spring Data JPA für Fachobjekte, `JdbcTemplate` mit Batch-Inserts
  für Massenimporte. `open-in-view: false`, damit beim Rendern keine versteckten
  Abfragen entstehen.
- **Schema:** Flyway verwaltet alle Änderungen; Hibernate prüft nur (`ddl-auto: validate`).

**Umfang (Stand 08.12.2026):** 143 Java-Klassen, 57 Testklassen mit 272 Tests,
32 Flyway-Migrationen, 9 REST-Controller, 44 Thymeleaf-Vorlagen.

**Technologien:** Java 21, Spring Boot 4.1.1, Spring Security, Spring Data JPA,
PostgreSQL 16, Flyway, Thymeleaf, Maven, JUnit, Mockito, MockMvc, H2 (Tests),
JaCoCo, SonarQube Cloud, GitHub Actions, Docker Compose.

## Lokal starten

**Voraussetzungen:** Java 21, Docker mit Compose und ein freier Port `5432`.
Maven muss nicht installiert sein, der Maven Wrapper liegt im Projekt.

PostgreSQL per Docker starten und die Anwendung auf dem Host ausführen (PowerShell):

```powershell
$env:POSTGRES_PASSWORD = "produktkompass_local_pw"
docker compose up -d postgres
$env:RECOVERY_BASE_URL = "http://localhost:8082"
.\mvnw.cmd spring-boot:run
```

Danach führt **http://localhost:8082** zum Produktkatalog unter `/products`.
Flyway richtet das Schema beim Start ein. Unter macOS/Linux `./mvnw` statt
`.\mvnw.cmd` verwenden.
Wird bereits ein PostgreSQL-Volume verwendet, ändert eine neue Umgebungsvariable
dessen bestehendes Passwort nicht automatisch.

**Erster Rundgang:** Im Katalog ein Produkt suchen und die Details öffnen. Danach
als Demo-Benutzer `max` / `pw` anmelden und Favoriten oder Einkaufsliste ausprobieren.
`admin` / `admin123` öffnet den Redaktionsbereich. Diese Demo-Zugänge gibt es nur
lokal; mit dem Profil `prod` werden sie nicht angelegt und der Demo-Hinweis auf der Login-Seite entfällt.

**Tests:**

```powershell
.\mvnw.cmd verify                 # Java-Tests und JaCoCo-Bericht (target\site\jacoco\index.html)
node --test src\test\js\cart-search.test.js src\test\js\paged-picker.test.mjs src\test\js\favorites.test.js   # JavaScript-Tests (Node.js 24)
```

Profile, lokale PostgreSQL-Installation und Produktivbetrieb:
[Entwicklung, CI und Betrieb](docs/entwicklung-und-betrieb.md).

## Qualitätssicherung

- **CI:** Bei jedem Pull Request und jedem Push auf `main` baut GitHub Actions das
  Projekt mit Java 21, führt alle Tests aus und erzeugt den Coverage-Bericht
  ([Workflow](.github/workflows/build.yml)).
- **Statische Analyse:** SonarQube Cloud analysiert Code und Testabdeckung bei jedem Lauf.
- **Geschützter Hauptzweig:** Änderungen an `main` laufen nur über Pull Requests,
  und der Build-Check muss grün sein.
- **Tests:** Unit-Tests mit Mockito, Integrationstests mit Spring-Kontext und MockMvc,
  darunter vollständige Abläufe wie Registrierung → Login → Favorit → Logout,
  Zugriffsregeln je Rolle, CSRF, Rate-Limits und gleichzeitige Token-Einlösung.

## Projektstand und Grenzen

Die Anwendung ist **noch nicht fertig** und kein produktionsreifes oder vollständig
redaktionell geprüftes Angebot.

- **Datenqualität:** Open Food Facts liefert Community-Daten, die getrennt von
  redaktionellen Angaben gekennzeichnet sind. Ein Prüfdatum belegt nicht, dass alle
  Angaben eines Produkts vollständig geprüft wurden.
- **Alternativen und Händlerlisten:** Automatische Vorschläge sind keine
  redaktionelle Empfehlung. Händlerdaten sind importierte Momentaufnahmen ohne
  Garantie für Preise, Sortiment oder Verfügbarkeit; der Demo-Händlerkatalog ist synthetisch.
- **Rezeptideen:** Mealie ist optional und durchsucht nur selbst angelegte Rezepte;
  Mengen und Allergene werden nicht zuverlässig geprüft.
- **Sicherheit und Betrieb:** Die Schutzmechanismen ersetzen keine abschließende
  Sicherheitsprüfung. Für einen öffentlichen Betrieb fehlen unter anderem eine
  gehärtete Deployment-Konfiguration, HTTPS und ein SMTP-Dienst; MFA und ein
  sicherer Wechsel der Wiederherstellungsadresse sind noch nicht umgesetzt.

## Nächste Schritte

Was ich am bestehenden Code verbessern würde, jeweils mit Grund:

- **Dockerfile mehrstufig bauen:** Heute startet der Container `mvnw spring-boot:run`
  in einem reinen JRE-Image und läuft als root. Besser: Mit dem JDK ein JAR bauen,
  nur das JAR in ein schlankes JRE-Image kopieren und als normaler Benutzer starten.
- **Docker Compose absichern:** PostgreSQL nicht an allen Netzwerkschnittstellen
  veröffentlichen und kein Standardpasswort vorgeben.
- **Demo-Konten nur auf Wunsch:** Ein eigenes Profil `demo` statt „alles außer `prod`“,
  damit ein vergessenes Profil keinen Admin mit bekanntem Passwort erzeugt.
- **Zentrale Fehlerbehandlung:** Fachliche Ausnahmen in den Services und ein
  `@RestControllerAdvice` mit `ProblemDetail` (RFC 9457) statt
  `ResponseStatusException` in der Fachlogik.
- **Tests gegen echtes PostgreSQL:** Testcontainers ergänzen, weil H2 Dialekt und
  Funktionen von PostgreSQL nicht vollständig nachbildet.
- **`equals`/`hashCode` der Entities:** Gleichheit nur bei gesetzter ID, fester
  Hashwert pro Klasse.
- **Favoriten:** Ein Test, der das doppelte Hinzufügen prüft. Für die REST-API `PUT`
  statt `POST` beim Hinzufügen, weil die Operation idempotent ist. Gleichzeitige
  Anfragen aus zwei Tabs können heute noch am Primärschlüssel scheitern, statt nichts zu tun.
- **Suche:** Synonyme, Normalisierung von Umlauten und ein Trigramm-Index. Vorher
  ein festes Testset mit bewerteten Treffern, damit jede Änderung messbar ist.

## Dokumentation

| Thema | Inhalt |
|---|---|
| [Katalog, Suche und Redaktion](docs/katalog-und-redaktion.md) | Seitenabfragen, Such-API, Alternativensuche, Admin-Bereich, Quellen, Rollen, Fehlerseiten |
| [Sicherheit](docs/sicherheit.md) | Login-Schutz, Rate-Limits, Passwortregel, Passwort-Wiederherstellung, Passwort- und E-Mail-Wechsel im Profil, Mailpit-Demo, CSRF |
| [Open-Food-Facts-Daten](docs/open-food-facts.md) | Datenmodell, Testimport, Zuordnungen, Anzeige, Filtersemantik |
| [Einkaufsliste und Händlerlisten](docs/warenkorb-und-einkaufslisten.md) | Einkaufsliste und Tag-Suche, Händlerkataloge, Mealie-Anbindung |
| [Entwicklung, CI und Betrieb](docs/entwicklung-und-betrieb.md) | Profile, lokale Datenbank, CI- und Sonar-Einrichtung, Profil `prod` |

## Entwicklung mit KI-Unterstützung

ProduktKompass entstand mit Unterstützung von GitHub Copilot. Idee, Fachregeln und
Architekturentscheidungen stammen von mir, etwa dass „unbekannt“ nicht „frei von“
bedeutet oder dass Importe ganz oder gar nicht gelten. Vorschläge der KI prüfe ich,
teste sie und kann jede Stelle im Code erklären.

## Lizenz

Noch keine Lizenz festgelegt.
