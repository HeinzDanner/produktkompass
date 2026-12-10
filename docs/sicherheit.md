# Sicherheit: Login, Rate-Limits, Passwort-Wiederherstellung und CSRF

Teil der Projektdokumentation von ProduktKompass. Überblick, Schnellstart und technische Schwerpunkte stehen in der [README](../README.md).

## Login-Schutz und Rate-Limits

Passwörter werden mit BCrypt (zufälliges Salt, Standard-Kostenfaktor 10) gespeichert.
Nach fünf fehlgeschlagenen Anmeldungen ist ein vorhandenes Konto 15 Minuten gesperrt.
Versuche während einer Sperre verlängern sie nicht. Nach Ablauf beginnt der
Fehlversuchszähler beim nächsten falschen Passwort wieder mit 1; eine erfolgreiche
Anmeldung setzt Zähler und Sperre zurück. Datenbank-Zeilensperren serialisieren
gleichzeitige Aktualisierungen des Login-Zählers.

Zusätzlich gelten folgende feste Zeitfenster je Client-IP und Anwendungsinstanz:

| Aktion | Limit |
|---|---|
| Formular-Login und API-Aufrufe mit HTTP Basic, gemeinsam | 20 Anfragen pro Minute |
| Web- und API-Registrierung, gemeinsam | 5 Anfragen pro 15 Minuten |
| Passwort im Profil ändern (`POST /account/password`) | 5 Anfragen pro 15 Minuten |
| Produktmeldungen, über alle Produkt-IDs hinweg | 10 Anfragen pro 15 Minuten |

Auch erfolgreiche, ungültige und CSRF-abgewiesene Anfragen verbrauchen das jeweilige
Kontingent. Unbekannte Benutzernamen werden ebenfalls vom IP-Limit erfasst.
Überschreitungen liefern HTTP 429, eine sichtbare Fehlermeldung und `Retry-After`
in Sekunden. Abgewiesene Anfragen verlängern das Zeitfenster nicht. Öffentliche
Katalogabfragen ohne Basic-Anmeldung bleiben davon unberührt.

Der Filter läuft in beiden Spring-Security-Filterketten vor CSRF und
Authentifizierung. Er hält höchstens 10.000 aktive IP-/Aktionsfenster im Speicher,
entfernt abgelaufene Einträge und verdrängt keine aktiven Limits. Bei ausgeschöpftem
Speicher werden neue IP-/Aktionskombinationen ebenfalls mit 429 abgewiesen.
Die Limits sind standardmäßig aktiv; für isolierte Tests kann
`produktkompass.security.rate-limiting.enabled=false` gesetzt werden.
Die dedizierten Rate-Limit-Integrationstests aktivieren sie ausdrücklich.

**Betriebsgrenzen:** Neustarts setzen die IP-Kontingente zurück. Mehrere Instanzen
teilen sie nicht; dafür ist ein gemeinsamer Limiter im Reverse Proxy/API-Gateway
oder z. B. mit Redis notwendig. Nutzer mit derselben öffentlichen IP teilen ein
Kontingent. Feste Zeitfenster erlauben kurze Bursts an der Fenstergrenze.
Verteilte Angriffe werden durch IP-Limits allein nicht verhindert.

Der Filter verwendet `request.getRemoteAddr()`, nicht direkt einen
`X-Forwarded-For`-Header. Im Profil `prod` verarbeitet Spring Forwarded-Header:
Der Reverse Proxy muss externe Forwarded-/X-Forwarded-Header entfernen und selbst
korrekt setzen; die Anwendung darf nicht direkt aus dem Internet erreichbar sein.
HTTPS/TLS muss dort eingerichtet werden. Die vorhandene separate Meldung für
gesperrte Konten bleibt bestehen; MFA und eine Content Security Policy sind noch
nicht global implementiert. Wiederherstellungsseiten haben eine eigene restriktive
Content Security Policy.

## Passwort vergessen und bestätigte Wiederherstellungsadresse

Auf der Login-Seite gibt es „Passwort vergessen?“. Neue und bestehende Benutzer
hinterlegen ihre E-Mail-Adresse nach der Anmeldung im Profil `/account`
(Abschnitt „E-Mail & Sicherheit“, erreichbar über den Benutzernamen in der
Navigation) und bestätigen dabei ihr aktuelles Passwort. Das Formular postet auf
`/account/security/email`; Eingabefehler leiten fest auf `/account` zurück
(Post/Redirect/Get), das Passwort wird dabei nie zwischengespeichert oder
zurückgegeben. Die alte Adresse `/account/security` leitet fest auf `/account` um.
Anschließend
muss der Link im Postfach per Button bestätigt werden. Ohne vorher bestätigte
Adresse ist kein Self-Service-Reset möglich. Eine bereits bestätigte Adresse kann
im Profil geändert werden (siehe [Bestätigte Adresse ändern](#bestätigte-adresse-ändern)).

Die öffentliche Wiederherstellung fragt den **Benutzernamen**, nicht eine neue
Zieladresse ab. Für vorhandene, unbekannte, deaktivierte und nicht bestätigte Konten
ist die Rückmeldung gleich. Jede syntaktisch gültige Anfrage wird in dieselbe
begrenzte Hintergrundwarteschlange gestellt, damit SMTP-Latenz keine Konten verrät.
Die Rückmeldung bestätigt ausdrücklich nicht, dass eine Nachricht zugestellt wurde.

| Schutz | Umsetzung |
|---|---|
| Token-Erzeugung | 32 zufällige Bytes mit `SecureRandom` (256 Bit), URL-safe Base64 |
| Speicherung | Nur SHA-256-Hash des Tokens; Passwörter weiterhin BCrypt |
| Ablauf | E-Mail-Bestätigung nach 30 Minuten, Passwort-Reset nach 15 Minuten |
| Einmaligkeit | Zeilensperre und atomarer Passwortwechsel mit Tokenlöschung; parallele Einlösungen erlauben nur einen Wechsel |
| Zweckbindung | Getrennte Hash-Felder für Bestätigung und Passwort-Reset |
| Erneute Anforderung | Ein gültiger Reset-Link wird nicht durch anonyme neue Anfragen ersetzt; Bestätigungsversand höchstens einmal pro Minute je Konto |
| Rate-Limits je IP | Reset-Anforderung 5/15 Minuten; Adresse hinterlegen oder ändern gemeinsam 5/15 Minuten; Bestätigung und Reset-Einlösung gemeinsam 10/Minute |
| Webschutz | CSRF auf allen POSTs; GET-Aufrufe verändern nichts und verbrauchen keinen Token |
| Browser | `Cache-Control: no-store`, `Referrer-Policy: no-referrer`, restriktive CSP auf Recovery-Seiten und allen Seiten unter `/account` |
| Passwortwahl | Einheitliche Regel für Registrierung, Reset und Profil: mindestens 15 Zeichen, keine erzwungenen Zeichenklassen, höchstens 72 UTF-8-Bytes wegen BCrypt; keine leeren Passphrasen |
| Sitzungen | Credential-Version in der DB; ältere Web-/API-Sessions werden beim nächsten Zugriff abgewiesen und invalidiert |
| Benachrichtigung | E-Mail nach Passwortwechsel; Hinweise an die alte Adresse bei angeforderter und abgeschlossener Adressänderung; keine automatische Anmeldung |
| Audit | Bestätigung, Passwortwechsel (`PASSWORD_CHANGED`), Adresswechsel (`EMAIL_CHANGED`, `EMAIL_CHANGE_DISCARDED`) ohne Token oder Passwort im Audit-Detail |

E-Mail-Fehler rollen Token-/Passwortänderungen zurück. Beim angemeldeten
Bestätigungsversand oder Reset erscheint HTTP 503; Hintergrundfehler werden ohne
Adressen, Token oder SMTP-Inhalte protokolliert. Die Warteschlange hält maximal
100 ausstehende Anfragen; bei Überlast erhält der Aufrufer HTTP 503.
Sie ist nicht persistent: Bei einem Prozessabbruch können noch nicht bearbeitete
Anfragen verloren gehen. Mailversand und Datenbank sind keine verteilte Transaktion;
ein seltenes Commit-Problem nach bereits versendeter Mail kann einen ungültigen
Link erzeugen. Für größere Deployments ist eine transaktionale Outbox sinnvoll.
Ausgehende SMTP-Verbindungen haben kurze Connect-/Read-/Write-Timeouts.
Normale Anwendungslogs (INFO/WARN) enthalten weder Passwörter, E-Mail-Adressen
noch Tokens oder SMTP-Fehlerdetails. Request-Body- und SQL-Parameter-Logging darf
für Kontodaten nicht aktiviert werden.

### Einheitliche Passwortregel

Web- und API-Registrierung, Passwort-Reset und Passwortwechsel im Profil verwenden
dieselbe Prüfung: mindestens 15 Unicode-Zeichen (Codepoints), höchstens 72
UTF-8-Bytes wegen BCrypt, keine erzwungenen Zeichenklassen und keine ausschließlich
leeren Passphrasen. Die Bean-Validation-Annotation `@StrongPassword` und
`AccountRecoveryService.requireResetPassword` verwenden `PasswordPolicy`.
Bestehende, kürzere Passwörter werden beim Login nicht nachträglich abgewiesen.
Fehlermeldungen von Web und API enthalten nie die abgelehnten Passwortwerte.

### Passwort im Profil ändern

Unter „E-Mail & Sicherheit“ in `/account` sendet ein Formular aktuelles Passwort,
neues Passwort und Wiederholung mit CSRF an `POST /account/password`. Der Service
sperrt die Benutzerzeile und prüft aktives, nicht gesperrtes Konto,
`PasswordEncoder.matches`, Passwortregel, Wiederholung und Unterschied zum alten
Passwort. Erfolg speichert den Hash, erhöht `credential_version`, verwirft offene
Reset-Tokens und eine ausstehende Adressänderung, schreibt `PASSWORD_CHANGED` ins
Audit-Log und sendet bei bestätigter Adresse einen Hinweis per E-Mail.

Die aktuelle Sitzung wird sofort abgemeldet; das feste Ziel
`/login?passwordChanged` zeigt einen Hinweis. Andere Web- und API-Sitzungen werden
beim nächsten Zugriff über die Credential-Version abgewiesen. Fehler führen per
Post/Redirect/Get fest nach `/account#sicherheit`; geflasht werden nur Meldungen,
niemals Passwörter.

### Bestätigte Adresse ändern

Nur bei bereits bestätigter Adresse zeigt das Profil ein Formular für neue Adresse
und aktuelles Passwort (`POST /account/security/email-change`, CSRF). Die neue
Adresse muss gültig und von der bisherigen verschieden sein; höchstens eine
Bestätigungsnachricht pro Minute und Konto (gemeinsame Sperre mit der ersten
Bestätigung).

Migration `V33` ergänzt `app_users.pending_recovery_email VARCHAR(254)`. Bis zur
Bestätigung bleibt `recovery_email` unverändert und bestätigt; auch „Passwort
vergessen“ versendet ausschließlich an diese alte Adresse. Die neue Adresse erhält
den Bestätigungslink (Token wie oben, 30 Minuten gültig), die alte einen Hinweis
mit Handlungsanweisung (Passwort ändern/Administrator kontaktieren). Das Profil
zeigt „Bestätigung an … ausstehend“.

Eine weitere Anfrage ersetzt ausstehende Adresse und Token; der alte Link wird
ungültig. „Änderung verwerfen“ (`POST /account/security/email-change/discard`)
löscht die ausstehende Adresse samt Link (Audit `EMAIL_CHANGE_DISCARDED`). Ein
Reset oder Profil-Passwortwechsel verwirft sie ebenfalls, damit eine übernommene
Sitzung keinen späteren Wechsel vorbereiten kann.

Der vorhandene `/verify-email`-Flow übernimmt per POST die neue Adresse als
bestätigte `recovery_email`, leert die Pending- und Token-Felder, verwirft offene
Reset-Links, schreibt `EMAIL_CHANGED` ins Audit-Log und sendet einen zweiten
Hinweis an die alte Adresse. Mailfehler rollen die Änderung zurück.

### Lokale Demo mit Mailpit

```powershell
docker compose --profile mail up -d mailpit
```

Starte ProduktKompass wie bisher lokal. Standardmäßig gehen Mails an
`localhost:1025`; das Testpostfach ist unter **http://localhost:8025** erreichbar.
Bei lokalem App-Start auf Port `8082` muss vor dem Start
`RECOVERY_BASE_URL=http://localhost:8082` gesetzt werden, damit die Links auf die
richtige Adresse zeigen (siehe [Lokal ausprobieren](../README.md#lokal-starten)).
Mailpit stellt keine Nachrichten ins Internet zu. Verwende erfundene Adressen,
z. B. `demo@example.org`. Beide veröffentlichten Mailpit-Ports sind nur an Loopback
gebunden; Postfach und SMTP dürfen nicht öffentlich zugänglich gemacht werden.

Demoablauf: anmelden → Benutzername (Profil) → Adresse mit aktuellem Passwort hinterlegen
→ Mailpit öffnen → Link öffnen und bestätigen → abmelden → Passwort vergessen
→ Benutzernamen eingeben → Reset-Mail öffnen → neue Passphrase setzen → neu anmelden.

Für die App im Compose-Netz:

```powershell
docker compose --profile mail up -d
```

Die App verwendet dann den SMTP-Host `mailpit` und Port `8080`. Das vollständige
Container-Setup ist ein Entwicklungsszenario und noch kein Produktionsdeployment.

### Produktion

Profil `prod` aktivieren und folgende Umgebungsvariablen bereitstellen:

| Variable | Bedeutung |
|---|---|
| `RECOVERY_BASE_URL` | Feste öffentliche HTTPS-Origin, z. B. `https://produktkompass.example.org` |
| `RECOVERY_MAIL_FROM` | Beim SMTP-Anbieter zugelassene Absenderadresse |
| `SMTP_HOST` / `SMTP_PORT` | SMTP-Server; Standardport im Produktionsprofil 587 |
| `SMTP_USERNAME` / `SMTP_PASSWORD` | SMTP-Zugangsdaten aus Deployment-Secrets, niemals ins Repo |

Im Produktionsprofil sind SMTP-Authentifizierung und STARTTLS zwingend aktiviert;
die Serveridentität wird geprüft. Die Basis-URL wird validiert und **nicht** aus
Host-/Forwarded-Headern übernommen. HTTP ist ausschließlich lokal erlaubt, nicht
im Produktionsprofil. SPF/DKIM/DMARC beim Mailanbieter einrichten, Zustellfehler
überwachen und App/Proxy-Zugriffslogs so konfigurieren, dass Query-Strings mit
Recovery-Tokens nicht protokolliert werden. Links und Testpostfächer enthalten
Anmeldegeheimnisse und dürfen nicht geteilt werden.

Dies ist kein vollständiger Identity-Provider: MFA und eine Prüfung gegen bekannte
kompromittierte Passwörter fehlen weiterhin.

## Registrierung und CSRF-Schutz

Die Weboberfläche bündelt Anmeldung und Registrierung unter `/login`. Alte Links
auf `GET /register` leiten zu `/login?mode=register` weiter. Die Formulare senden
weiterhin getrennt an `POST /login` bzw. `POST /register`. Der Hinweis auf den
Demo-Admin wird serverseitig ausgeblendet, sobald das Profil `prod` aktiv ist
(auch zusammen mit anderen Profilen).

Die öffentliche Web- und API-Registrierung legt ausschließlich `USER`-Konten an.
Die API akzeptiert `username` (3 bis 50 Zeichen) und `password` nach der
[einheitlichen Passwortregel](#einheitliche-passwortregel). Ein zusätzlich
mitgesendetes `role`-Feld wird ignoriert; Rollenänderungen erfolgen nur über
die geschützte Admin-Benutzerverwaltung.

Alle schreibenden Web- und API-Anfragen benötigen einen gültigen CSRF-Token.
Thymeleaf fügt ihn automatisch in POST-Formulare ein. Auch Login und Logout
sind geschützt; Logout erfolgt per POST, nicht per GET.

Für API-Clients mit der derzeitigen HTTP-Basic-Anmeldung gilt:

1. `GET /api/v1/csrf` aufrufen; bei geschützten Aktionen bereits dabei
   die Basic-Anmeldedaten mitsenden.
2. Den Session-Cookie behalten. Die JSON-Antwort enthält `headerName`,
   `parameterName` und `token`.
3. Bei POST/PUT/DELETE den Token im genannten Header (`X-CSRF-TOKEN`)
   zusammen mit dem Session-Cookie und gegebenenfalls Basic-Anmeldedaten senden.

Ohne gültigen Token antwortet der Server mit HTTP 403. Öffentliche
GET-Abfragen benötigen keinen Token. Nach einem Web-Login oder Logout muss
ein neuer Token geladen werden. HTTP Basic darf außerhalb der lokalen
Entwicklung nur über HTTPS verwendet werden; mobile Token-Anmeldung wird
in einem späteren Schritt separat eingeführt.

## Schutz gegen Brute-Force-Logins

Nach 5 aufeinanderfolgenden Fehlversuchen wird ein Benutzerkonto für 15 Minuten
automatisch gesperrt (`AppUserService.MAX_FAILED_LOGIN_ATTEMPTS` /
`LOCKOUT_DURATION`). Ein erfolgreicher Login setzt den Zähler zurück.

- Falsches Passwort/unbekannter Benutzername → `/login?error`
- Konto gesperrt → `/login?locked` mit eigener Meldung
- Selbst das korrekte Passwort wird während der Sperre abgelehnt
- Umgesetzt über einen `AuthenticationEventPublisher`-Listener
  (`config/LoginAttemptListener.java`) und zwei neue Spalten in `app_users`
  (`failed_login_attempts`, `locked_until`, Migration `V11`)
- Falls ein Testkonto (z. B. `max`) versehentlich gesperrt wird, kann die Sperre
  manuell per SQL aufgehoben werden:
  ```sql
  UPDATE app_users SET failed_login_attempts = 0, locked_until = NULL WHERE username = 'max';
  ```
