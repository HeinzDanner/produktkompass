# Katalog, Suche und Redaktion

Teil der Projektdokumentation von ProduktKompass. Überblick, Schnellstart und technische Schwerpunkte stehen in der [README](../README.md).

## Paginierte Produktsuche

Die öffentliche Suche unter `/products` filtert direkt in der Datenbank und
zeigt standardmäßig 20 Produkte pro Seite. `page` beginnt bei 0; `size` muss
zwischen 1 und 50 liegen. Die Navigation erhält alle aktiven Filter. Eigene
Tags berücksichtigen sowohl direkt markierte Produkte als auch Produkte
markierter Marken; fremde oder unbekannte Tags liefern HTTP 404.

Die REST-Listen haben nun ein **geändertes Antwortformat**: statt eines
unbegrenzten JSON-Arrays liefern sie ein Objekt mit `content`, `page`, `size`,
`totalElements` und `totalPages`:

```text
GET /api/v1/products?page=0&size=20
GET /api/v1/products/search?name=hafer&page=0&size=20
```

Die Such-API unterstützt außerdem `brandId`, `categoryId`, `label`,
`includeOpenFoodFactsLabels`, `nutritionGrade` und `madeInGermany`
(Semantik siehe „Filtersemantik“). Listen enthalten kompakte Produktdaten,
das Merkmal `openFoodFactsDataAvailable` sowie additiv `labels` (redaktionell),
`openFoodFacts` (normalisierte OFF-Werte) und `display` (quellenneutrale Darstellung);
der Detail-Endpunkt ergänzt `display` und `openFoodFactsData.normalized`.
OFF-Quellenangaben bleiben über
`GET /api/v1/products/{id}` im separaten Feld `openFoodFactsData` verfügbar.
Quellen, Labels und Alternativen sind ebenfalls im Detail-Endpunkt enthalten.
Sortiert wird nach Name und ID.

Migration V12 ergänzt Indizes für Sortierung, Marken, Unternehmen, Nutri-Score
sowie Kategorie- und Labelverknüpfungen. Die Textsuche verwendet weiterhin
Teilwortsuche; für sehr große OFF-Bestände sind später PostgreSQL-Trigram-
oder Volltextindizes und Lastmessungen vorgesehen. Katalog- und Stammdatenlisten
laden inzwischen begrenzte Seiten. Migration V13 ergänzt ein getrenntes
Provenienzmodell für OFF-Angaben; große Importe erst nach Bau des Importers und
Messungen mit einem kleinen Testbestand starten.

### Automatische Alternativensuche

Redaktionell zugewiesene Alternativen haben Vorrang und bleiben vollständig
erhalten. Sind keine hinterlegt, sucht die Datenbank Produkte mit mindestens
einer gemeinsamen Kategorie und liefert höchstens sechs Vorschläge.
Das Ausgangsprodukt wird ausgeschlossen.

Die Rangfolge entspricht der bisherigen Ähnlichkeitsberechnung:
gleicher Nutri-Score zählt zwei Punkte, gleiche Verpackungsart und gleiche
Herstellerland-Angabe jeweils einen Punkt, jedes gemeinsame Label einen Punkt.
Wie bisher gelten dabei auch zwei fehlende Angaben als gleich; dies ist keine
Aussage über geprüfte Qualität. Bei Punktgleichheit entscheidet die Produkt-ID.
Die Ergebnisse sind Ähnlichkeitsvorschläge, keine automatisch redaktionell
verifizierten Alternativen.

Die Datenbank wählt zunächst nur die besten sechs IDs aus. Zugehörige Details
werden danach gezielt geladen, ohne den gesamten Katalog in Java einzulesen.
Webseite und `GET /api/v1/products/{id}/alternatives` verwenden dieselbe Logik.
Für sehr große Bestände stehen Messungen der Ranking-Abfrage noch aus.

Die Webseite kennzeichnet die Herkunft ausdrücklich als „Redaktionell
zugeordnete Alternativen“ oder „Automatische Ähnlichkeitsvorschläge“.
Eine redaktionelle Zuordnung allein ist kein Nachweis gleicher Eigenschaften
oder einer vollständigen Prüfung. Die API behält ihr JSON-Listenformat bei
und liefert zusätzlich `X-Alternative-Origin`: `EDITORIAL`, `AUTOMATIC`
oder `NONE` (keine Treffer). Der Service ermittelt Herkunft und Produkte
gemeinsam; die Controller leiten die Herkunft nicht aus den Treffern ab.

## Admin-Bereich

Der Admin-Bereich unter `/admin` (Rolle `ADMIN` oder `EDITOR`) bietet:

- Anlegen, Bearbeiten und Löschen von Produkten, Marken, Kategorien, Unternehmen und Quellen
- Feldbezogene Validierungsfehler direkt im jeweiligen Formular
- Automatische Datenqualitätswarnungen (z. B. Produkt ohne Marke, ohne Quelle oder Quelle ohne Prüfdatum)
- Ein Audit-Log unter `/admin/audit-log`, das Änderungen (CREATE/UPDATE/DELETE) mit Zeitstempel und Bearbeiter protokolliert
- Eine JavaScript-Bestätigung ("Wirklich löschen?") vor jedem Löschvorgang, um versehentliches Löschen zu verhindern

Der gemeinsame `AuditLogService` ermittelt den Bearbeiter aus der authentifizierten
Spring-Security-Sitzung bzw. API-Anmeldung, nicht aus Formulareingaben. Ohne
authentifizierten Benutzer wird `SYSTEM` gespeichert. Migration V23 ergänzt die
optionale Spalte `actor`; vorhandene Einträge bleiben unverändert und werden als
„Nicht erfasst (Altbestand)“ angezeigt. Auch die Audit-API liefert `actor`.
Der `EditorialAssessmentService` protokolliert nun ebenfalls Anlegen, Ändern
und Löschen. Fachänderung und Audit-Eintrag gehören zur selben Transaktion.
Das Log enthält weiterhin Aktionsbeschreibungen, keine vollständigen
Vorher-/Nachher-Snapshots aller Felder.

### Quellen und Prüfdatum anzeigen

Auf der Produktdetailseite stehen unter „Datenquellen und Herkunft“ die
zugeordneten Katalogquellen mit Link, Quellentyp und Prüfdatum
(`dd.MM.yyyy HH:mm`, ohne zusätzliche Zeitzonenumrechnung).
Fehlender Typ wird als „Nicht angegeben“, fehlendes Prüfdatum als
„Kein Prüfdatum hinterlegt“ ausgewiesen. Ohne Quellenzuordnung erscheint
„Keine Katalogquelle zugeordnet.“; vorhandene OFF-Provenienz bleibt davon
unabhängig sichtbar. Ein Quellenprüfdatum ist kein Nachweis einer
vollständigen Prüfung aller Produktangaben.

Die Quellenliste in der Administration verwendet dieselbe Darstellung.
Prüfdaten bleiben optional und werden weder aus Importzeitpunkten noch aus
Produktänderungen abgeleitet. Die API liefert weiterhin das gespeicherte
`verifiedAt` bzw. `null`.

Beim Anlegen und Bearbeiten akzeptieren Webformular, API und Service nur
absolute HTTP(S)-Quellenadressen mit Host und ohne eingebettete Zugangsdaten.
Die Syntaxprüfung ruft die Adresse nicht auf und bestätigt weder
Erreichbarkeit noch inhaltliche Qualität. Prüfdaten dürfen nicht in der
Zukunft liegen (maßgeblich ist die Serverzeit). Ungültige Eingaben werden
abgelehnt; bestehende Quellen werden nicht automatisch verändert.

### Historischer MVP-Abgleich (Oktober 2026)

Dieser Abgleich dokumentiert den damaligen Stand vor Beginn des offiziellen
Capstones. „Fertig“ bezeichnet hier nur den technischen MVP-Umfang des jeweiligen
Bereichs, nicht den Abschluss des Projekts oder die Vollständigkeit und
redaktionelle Prüfung des gesamten Datenbestands.

| Bereich | Stand | Einordnung |
|---|---|---|
| Katalog | Fertig | Produktdetails, Marken/Unternehmen, Kategorien, öffentliche Suche ohne Anmeldung und API vorhanden; zusätzliche Warenkorbsuche mit persönlichen Tags. |
| Quellen / Prüfdatum | Teilweise fertig | Quellenzuordnung, öffentlich sichtbares Prüfdatum und Qualitätswarnungen vorhanden; fehlende Belege oder Prüfdaten sind erkennbar, verhindern das Anzeigen eines Produkts aber nicht. Redaktionelle Datenpflege bleibt erforderlich. |
| Alternativen | Teilweise fertig | Redaktionelle Zuordnung und automatische Vorschläge vorhanden; automatische Ähnlichkeit ist keine redaktionelle Verifikation. Prüfung der zugewiesenen Alternativen bleibt redaktionelle Aufgabe. |
| Anmeldung | Fertig | Registrierung, Login/Logout, Rollen, CSRF und Kontosperren vorhanden. |
| Favoriten | Fertig | Benutzerbezogen, duplikatfrei; passende Favoriten vor anderen Suchtreffern, Ausschlüsse bleiben wirksam. |
| Administration | Fertig | CRUD der fünf Kernentitäten, Rollenverwaltung und Bearbeitung von Datenmeldungen vorhanden. |
| Audit-Log | Teilweise fertig | Kern-CRUD, Bewertungen, Rollen und Meldungsstatus protokolliert; neue Einträge mit Bearbeiter. Vollständige Feldhistorie und nachträgliche Zuordnung alter Einträge fehlen. |

Die Backend-Bereiche folgen überwiegend Controller → Service → Repository.
Im Warenkorb sind SQL, Tagkatalog, Suchprädikate und HTTP-Verarbeitung nun
getrennt. Außerhalb davon bleiben der große `AdminController` (mehrere
Verwaltungsbereiche und Qualitätswarnungen), ältere Vollkatalog-Suchmethoden
im `ProductService` und HTTP-Fehler im `ProductReportService` Aufräumkandidaten.
Das ist kein Anlass, funktionierende Bereiche ohne konkreten Bedarf umzubauen.

Die Produktliste unter `/admin` besitzt eine Datenbanksuche und Pagination
mit standardmäßig 20, maximal 50 Produkten pro Seite, z. B.
`/admin?query=hafer&page=0&size=20`. Produkthinweise zur Datenqualität beziehen
sich auf die aktuelle Ergebnisseite; Quellenhinweise beziehen sich auf die
aktuelle Ergebnisseite der Quellenliste.

Die Produktliste lässt sich zusätzlich über `quality` nach Quellenlücken filtern:
`ALL` (Standard), `MISSING_SOURCES` (keine zugeordneten Quellen),
`MISSING_REVIEW_DATE` (mindestens eine zugeordnete Quelle ohne Prüfdatum)
und `ANY_GAP` (eine der beiden Lücken). Textsuche und Qualitätsfilter wirken
gemeinsam in der Datenbank vor der Seiteneinteilung; Seitenlinks und
Validierungsfehler beim Anlegen erhalten den Filter. Eine Mischung aus Quellen
mit und ohne Prüfdatum zählt weiterhin als fehlendes Prüfdatum.
OFF-Importzeitpunkte ersetzen keine redaktionellen Quellen oder Prüfdaten.
Der Filter verändert keine Daten und erklärt ein Produkt nicht als vollständig geprüft.

Beim Bearbeiten eines Produkts lädt die Alternative-Auswahl nur die ersten
20 Produkte sowie bereits ausgewählte Alternativen. Mit JavaScript können
weitere Produkte gesucht und Ergebnisseiten geladen werden, ohne das
Bearbeitungsformular neu zu laden. Gewählte Alternativen bleiben während
der Suche und nach Formular-Validierungsfehlern erhalten. Ohne JavaScript
können die anfänglich geladenen Optionen weiterhin bearbeitet werden.
Die übrigen Stammdaten-Auswahllisten bieten ebenfalls Suche und Pagination
(siehe „Begrenztes Laden von Stammdaten“).

### Benutzer- und Rollenverwaltung

Nur Benutzer mit der Rolle `ADMIN` können unter `/admin/users`:

- alle registrierten Konten und deren Rolle anzeigen,
- Benutzer zwischen `USER`, `EDITOR` und `ADMIN` umstellen,
- gesperrte Konten entsperren und deren Fehlversuchszähler zurücksetzen.

`EDITOR` darf weiterhin redaktionelle Katalogdaten pflegen, hat aber keinen
Zugriff auf die Benutzerverwaltung. Als Schutz vor einem vollständigen
Administratorverlust kann die eigene Rolle nicht geändert und der letzte
verbliebene Administrator nicht herabgestuft werden. Rollenänderungen und
manuelle Entsperrungen erscheinen im Audit-Log. Eine geänderte Rolle wird für
den betroffenen Benutzer spätestens bei dessen nächstem Login wirksam.

## Fehlerseiten

Für die häufigsten Fehlerfälle gibt es eigene, gestaltete Seiten statt der
Spring-Boot-Whitelabel-Seite:

- `403` – Kein Zugriff (z. B. USER versucht, `/admin` aufzurufen)
- `404` – Seite nicht gefunden
- `500` – Unerwarteter Serverfehler
- Ein generischer Fallback für alle übrigen Fehlerstatuscodes

Die Vorlagen liegen unter `src/main/resources/templates/error/` und werden von
Spring Boots `BasicErrorController` automatisch anhand des HTTP-Status
ausgewählt. Sie zeigen weiterhin die normale Navigation inkl. Loginstatus an.

## Wichtige Hinweise

### Begrenztes Laden von Stammdaten

Die Produktlisten unter `/brands/{id}` und `/companies/{id}` sind ebenfalls
paginiert: `page` standardmäßig 0 (nullbasiert), `size` standardmäßig 20,
maximal 50. Die stabile Sortierung erfolgt nach Produktname und danach ID.
Auch „Meine Sammlungen“ (`/collections`, Favoriten und einzelne eigene Tags)
lädt Produkte seitenweise mit diesen Standardwerten und derselben Sortierung.
Marken eines Tags erscheinen dort nur als Links auf `/brands/{id}` und werden
nicht in ihre Produkte aufgeklappt. Die REST-Favoritenendpunkte und die
persönliche Tag-Zuordnungsübersicht sind davon unabhängig und bleiben
unpaginiert. Produkt- und Markendetails laden persönliche Tag-/Favoriteninfos
nur für die dort benötigten IDs, nicht sämtliche persönlichen Zuordnungen.

`GET /api/v1/brands`, `/api/v1/categories`, `/api/v1/companies` und
`/api/v1/sources` liefern
**statt eines JSON-Arrays jetzt ein stabiles Seitenobjekt**:
`{content: [...], page, size, totalElements, totalPages, hasNext, hasPrevious}`.
`page` ist nullbasiert (Standard 0), `size` standardmäßig 20 und auf 1–100
begrenzt; ungültige Seitennummern oder Seitengrößen liefern HTTP 400. `query` sucht ohne
Beachtung der Groß-/Kleinschreibung im Namen bzw. Quellentitel; `%`, `_`
und `!` sind dabei normale Suchzeichen. Sortierung: Name/Titel, danach ID.
GET-Einzelabfragen und Schreibendpunkte sowie deren Zugriffs-/CSRF-Regeln
bleiben unverändert.

Die Admin-Stammdatenlisten laden unabhängig je 20 Einträge. `brandQuery`/
`brandPage`, `categoryQuery`/`categoryPage`, `companyQuery`/`companyPage`
und `sourceQuery`/`sourcePage` steuern ihre Suche/Seite; Navigation und
Suchformulare behalten die Parameter der übrigen Listen bei.
Quellen-Datenqualitätswarnungen gelten nur für die aktuelle Quellenseite.

Auswahllisten für Marken, Kategorien, Unternehmen und Quellen laden
zunächst maximal 20 Einträge **plus alle bereits ausgewählten IDs**.
Suche und Vor-/Zurückblättern laden weitere Seiten über die genannten APIs,
ohne bestehende Auswahlen zu verlieren. Ohne JavaScript bleiben die initialen
Optionen und alle bestehenden Auswahlen verfügbar; weitere Optionen erfordern
JavaScript. Auch nach Formularvalidierungsfehlern bleiben übermittelte
Auswahlen außerhalb der initialen Seite erhalten. Nicht mehr vorhandene
ausgewählte IDs werden als „Nicht verfügbar“ sichtbar, nicht still entfernt.

- Lokale Entwicklung und Produktivbetrieb laufen beide gegen PostgreSQL,
  um Verhaltensunterschiede zwischen Testumgebung und echter Datenbank zu vermeiden.
- H2 wird ausschließlich noch von automatisierten Tests verwendet.
- Flyway verwaltet die Schema-Änderungen und macht die Datenbankmigrationen reproduzierbar.
- Server-seitige Zugriffsregeln (`SecurityConfig`) und deren Absicherung für anonym/USER/ADMIN sind
  durch `SecurityAccessTest` automatisiert abgedeckt.
- Ein vollständiger Web-Flow (Registrierung → Login → Favorit hinzufügen/entfernen → Logout)
  wird durch `WebFlowIntegrationTest` automatisiert geprüft.
- Die eigenen Fehlerseiten (403/404) werden durch `ErrorPageRenderingTest` gegen
  einen echten eingebetteten Server verifiziert.
