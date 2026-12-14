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

Der Admin-Bereich unter `/admin` (Rolle `ADMIN` oder `EDITOR`) ist auf
eigene Seiten aufgeteilt. Eine gemeinsame Unternavigation
(`fragments/admin-nav.html`) verbindet Übersicht, Produkte, Marken,
Unternehmen, Kategorien, Quellen, Meldungen, OFF-Zuordnung, OFF-Labels,
Händlerkataloge, Benutzer und Audit-Log; der aktive Eintrag trägt
`aria-current="page"`.
„Benutzer“ erscheint nur für `ADMIN`, nicht für `EDITOR`.

- **Übersicht `/admin`:** Kacheln mit Kennzahlen – Produkte gesamt, ohne Marke,
  ohne Unternehmen, ohne Kategorie, ohne Quellen, Quelle ohne Prüfdatum, offene
  Meldungen und nicht zugeordnete OFF-Kategorien. Die Zahlen entstehen per
  COUNT-Abfrage und verlinken auf die passend gefilterte Liste
  (z. B. `/admin/products?quality=MISSING_BRAND`, `/admin/reports?status=OPEN`,
  `/admin/category-mappings?unmappedOnly=true`). Die frühere Box
  „Datenqualitätswarnungen“ ist entfallen.
- **Produkte `/admin/products`:** Tabelle mit Name (Link zum Editor), Marke,
  Unternehmen, gekürzten Kategorien, Anzahl Quellen, Nutri-Score und
  Lücken-Badges. Die Liste enthält keine Löschknöpfe. Neue Produkte entstehen
  auf `/admin/products/new`.
- **Stammdaten** `/admin/brands`, `/admin/companies`, `/admin/categories`,
  `/admin/sources`: je eine Liste mit Suche (`query`) und Pagination (`page`,
  20 Einträge). Das Anlegen-Formular steht eingeklappt in `<details>` darüber
  und öffnet sich bei Validierungsfehlern automatisch.
- Feldbezogene Validierungsfehler direkt im jeweiligen Formular.
- Ein Audit-Log unter `/admin/audit-log`, das Änderungen (CREATE/UPDATE/DELETE)
  mit Zeitstempel und Bearbeiter protokolliert.

Alle POST-Adressen (`/admin/products`, `/admin/products/{id}`,
`/admin/brands`, `/admin/sources/{id}/delete` usw.) sind unverändert. Nach
Anlegen, Speichern oder Löschen leitet der Server auf die feste Listenseite des
jeweiligen Typs weiter (z. B. `/admin/brands`); Erfolg und Fehler erscheinen als
Hinweis oben auf der Seite. Ein Produkt wird auf seiner Bearbeiten-Seite im
Bereich „Produkt löschen“ gelöscht; dafür muss das Kästchen „Ja, endgültig
löschen“ angehakt sein. Ohne Bestätigung bleibt das Produkt erhalten. Beim
Löschen entfernt die Datenbank (Migration V34, `ON DELETE CASCADE`) auch alle
Verweise: Favoriten, Nutzer-Tag-Zuordnungen, Einkaufslisteneinträge, Einträge als
Alternative bei anderen Produkten, redaktionelle Bewertungen und Meldungen.
Gespeicherte Händlerlisten behalten ihre Zeilen ohne Produktverweis. Enum-Werte wie
Nutri-Score, Inhaltsstoffstatus, Labels und Verpackung erscheinen in der
Oberfläche mit deutschen Anzeigenamen.

### Produkteditor und redaktionelle Auswahl

Anlegen und Bearbeiten nutzen das gemeinsame Fragment `product-form` mit
`fieldset`/`legend` für Grunddaten, Zuordnung, Eigenschaften und Quellen.
Nur beim Bearbeiten gibt es zusätzlich Alternativen. Die Such-Picker bleiben
progressive Erweiterungen normaler Auswahllisten.
Bei gespeicherten OFF-Daten erscheint rechts (auf schmalen Bildschirmen darunter)
„Angaben laut Open Food Facts“ mit OFF-Badge: Marke, Kategorien, Nutri-Score,
Labels und Packungsgröße. Der Kasten nutzt `OpenFoodFactsView`/`off-detail`,
ist schreibgeschützt und übernimmt nichts automatisch in den Katalog.

Die Produktliste filtert neben `query` und `quality` nach exakten redaktionellen
Zuordnungen: `filterBrandId`, `filterCompanyId`, `filterCategoryId`, `filterSourceId`.
OFF-Angaben ersetzen keine Zuordnung. Unbekannte positive IDs liefern eine leere
Liste; nicht numerische oder nicht positive IDs und ungültige Enum-Werte liefern
HTTP 400. Die zusätzlichen Namen vermeiden eine Kollision mit den eigentlichen
Produktfeldern `brandId`/`companyId`. Alle Filter bleiben in GET-Suchformular,
Seitennavigation, Editor-Links, Hidden-Feldern und „Zurück zur Liste“ erhalten.

„Speichern und nächstes“ speichert und öffnet den nächsten passenden Eintrag
derselben Auswahl, sortiert nach Name und danach ID. Beim Bearbeiten zählt die
Position vor der Änderung, auch wenn der neue Name die Position verändert oder
das Speichern die ausgewählte Lücke schließt. Der Nachfolger wird begrenzt in der
Datenbank ermittelt; es wird kein Gesamtkatalog geladen. Ohne Nachfolger geht es
mit „Keine weiteren Produkte in dieser Auswahl.“ zur gefilterten Liste.
Das funktioniert auch ohne JavaScript. Redirect-Pfade sind fest; Filter werden
typisiert geprüft und Suchtexte mit `UriComponentsBuilder` kodiert.

### Stammdaten sicher löschen

Löschen steht nur auf den Bearbeiten-Seiten und benötigt wie beim Produkt die
Pflicht-Checkbox „Ja, endgültig löschen“. Zugeordnete Produkte blockieren das
Löschen: Die Fehlermeldung nennt die Anzahl und verlinkt die exakt gefilterte
Produktliste. Marken mit Nutzer-Tags oder zugeordneten OFF-Marken (Link auf
`/admin/off-brands?brandId=…`), Unternehmen mit Tochterunternehmen oder Marken
(Link auf die Markenliste),
Kategorien mit Unterkategorien oder OFF-Zuordnungen und Quellen mit
redaktionellen Bewertungen sind ebenfalls geschützt.
Bei OFF-Zuordnungen führt der Hinweis zu `/admin/category-mappings`.
Die Datenbank-Kaskade bleibt unverändert; es gibt dafür keine neue Migration
und keine automatische Entfernung von Zuordnungen.
Die gemeinsame Prüfung gilt auch für API-Löschwege (HTTP 409 bei Verwendung).
Verwendungskontrolle, Löschung und Audit-Eintrag laufen in einer Transaktion;
eine Zeilensperre verhindert neue gleichzeitige Verweise während des Löschens.

### OFF-Labels und OFF-Kategorien pflegen (Tabellenseiten)

`/admin/off-labels` und `/admin/category-mappings` (ADMIN und EDITOR) nutzen
dasselbe Tabellenlayout (`fragments/admin-batch.html`, CSS `.admin-batch-table`):
Begriff, Anzahl Produkte, Auswahl. Jede Auswahl hat ein eigenes (visuell
verstecktes) `<label>`. Pro Seite gibt es ein Formular mit „Änderungen speichern“;
Suche, Filter, Sortierung und Seite bleiben per GET und nach dem Speichern
erhalten (fester Redirect auf die jeweilige Seite). Alles funktioniert ohne
JavaScript.

Jede Zeile sendet den beim Laden angezeigten Wert als verstecktes Feld mit.
Der Server übernimmt nur Zeilen, deren Auswahl davon abweicht. Stimmt der
angezeigte Wert nicht mehr mit dem aktuellen Datenbankwert überein, hat jemand
die Zeile inzwischen geändert: Sie wird übersprungen, und es erscheint
„n Zeilen wurden inzwischen von jemand anderem geändert und nicht gespeichert.“
Jede übernommene Änderung landet im Audit-Log. Unvollständige Zeilen, unbekannte
IDs und ungültige Werte liefern HTTP 400.

**OFF-Labels:** Die Tag-Suche (Gäste-Katalog und Einkaufsliste)
bietet nur sichtbare OFF-Labels an. Migration V35 ergänzt
`off_labels.visibility` (`AUTO`, `SHOW`, `HIDE`; Standard `AUTO`).
`AUTO` zeigt ein Label, wenn es bei mindestens
`produktkompass.off-labels.min-products` Produkten (Standard 3) vorkommt und nicht
technisch ist. Die Produktschwelle gilt nur ohne Eingabe in „Tags finden“;
die Suche erreicht auch seltenere Labels. Technische Labels bleiben ausgeblendet.
„Immer zeigen“ (`SHOW`) und „Immer ausblenden“ (`HIDE`)
übersteuern die Automatik. Technische Labels erkennt `TechnicalOffLabels` mit
einfachen String-Prüfungen (keine regulären Ausdrücke): Recycling-Codes wie
`01-pet`/`05 PP`, Materialkürzel, Grüner Punkt/Point Vert/Triman, Gelber Sack,
ISO-Normen, HACCP, EAC, Nutri-Score-Marker, FSC-Lizenznummern (`fsc-c…`) und
Bio-Kontrollstellen-Codes (`de-oko-001`). Die Liste wurde aus den lokal
importierten Labels abgeleitet und ist erweiterbar. Labels, die bereits als
Produktlabel, Milch oder Nutri-Score angeboten werden, erscheinen nicht auf der
Seite. Filter: alle, sichtbar, ausgeblendet, technisch.
Bereits gespeicherte oder in der URL gewählte Labels bleiben auflösbar und
werden weiter als gewählt angezeigt, auch wenn sie inzwischen ausgeblendet sind.

Die Produktanzahl entsteht über eine gruppierte COUNT-Abfrage auf
`product_off_labels`, ohne Produkte zu laden. Sie läuft beim Laden der Tag-Optionen
(auch für Gäste). Bei der aktuellen Katalogröße ist das unkritisch; wächst der
Katalog deutlich, wäre ein kleiner Cache sinnvoll, der bei OFF-Import und bei
Änderung der Sichtbarkeit verworfen wird.

**Marken und Unternehmen:** Marken haben optional ein Unternehmen (Auswahl im
Marken-Editor, Spalte in der Markenliste). Die Tag-Suche folgt der Kette
OFF-Marke → Marke → Unternehmen → Mutterunternehmen über alle Ebenen.
`brand_owner` erzeugt keine Unternehmenszuordnung.

**OFF-Marken:** `/admin/off-brands` (Unternavigation „OFF-Marken“) zeigt
OFF-Marke, OFF-Tag, Anzahl Produkte, Marke („Nicht zugeordnet“) und Herkunft
(manuell/automatisch). Filter: alle, nicht zugeordnet, zugeordnet, automatisch;
Sortierung nach Anzahl Produkte (Standard) oder Name; zusätzlich `brandId` und
`minProducts` als GET-Filter. Eine manuelle Änderung setzt die Herkunft auf
„manuell“, auch beim Aufheben einer Zuordnung; automatische Zuordnungen
überschreiben manuelle Entscheidungen nie. „Neue Marke anlegen“ öffnet das
Anlegen-Formular unter `/admin/brands?create=true`. Beim Anlegen einer Marke
werden noch nie zugeordnete OFF-Marken mit exakt gleichem normalisierten Namen
automatisch zugeordnet, wenn genau eine redaktionelle Marke so heißt; die Meldung
„n OFF-Marken automatisch zugeordnet“ verlinkt die Zuordnungen. Umbenennen ändert
keine Zuordnung. Die Übersicht `/admin` zeigt „Nicht zugeordnete OFF-Marken (ab
n Produkten)“ mit Link auf den passenden Filter. Wächst die Zahl redaktioneller
Marken stark (Richtwert über 100), sollte die Auswahl pro Zeile durch eine Suche
ersetzt werden.

**OFF-Kategorien:** Spalten OFF-Begriff, Anzahl Produkte und Katalogkategorie.
Sortierung nach Name oder nach Anzahl Produkte (`sort=PRODUCTS`), damit häufige
Begriffe zuerst zugeordnet werden können. Validierung und Audit entsprechen der
bisherigen Einzelzuordnung.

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
| Katalog | Fertig | Produktdetails, Marken/Unternehmen, Kategorien, öffentliche Suche ohne Anmeldung und API vorhanden; zusätzliche Suche in der Einkaufsliste mit persönlichen Tags. |
| Quellen / Prüfdatum | Teilweise fertig | Quellenzuordnung, öffentlich sichtbares Prüfdatum und Lückenfilter vorhanden; fehlende Belege oder Prüfdaten sind erkennbar, verhindern das Anzeigen eines Produkts aber nicht. Redaktionelle Datenpflege bleibt erforderlich. |
| Alternativen | Teilweise fertig | Redaktionelle Zuordnung und automatische Vorschläge vorhanden; automatische Ähnlichkeit ist keine redaktionelle Verifikation. Prüfung der zugewiesenen Alternativen bleibt redaktionelle Aufgabe. |
| Anmeldung | Fertig | Registrierung, Login/Logout, Rollen, CSRF und Kontosperren vorhanden. |
| Favoriten | Fertig | Benutzerbezogen, duplikatfrei; passende Favoriten vor anderen Suchtreffern, Ausschlüsse bleiben wirksam. |
| Administration | Fertig | CRUD der fünf Kernentitäten, Rollenverwaltung und Bearbeitung von Datenmeldungen vorhanden. |
| Audit-Log | Teilweise fertig | Kern-CRUD, Bewertungen, Rollen und Meldungsstatus protokolliert; neue Einträge mit Bearbeiter. Vollständige Feldhistorie und nachträgliche Zuordnung alter Einträge fehlen. |

Die Backend-Bereiche folgen überwiegend Controller → Service → Repository.
In der Einkaufsliste sind SQL, Tagkatalog, Suchprädikate und HTTP-Verarbeitung nun
getrennt. Außerhalb davon bleiben ältere Vollkatalog-Suchmethoden
im `ProductService` und HTTP-Fehler im `ProductReportService` Aufräumkandidaten.
Das ist kein Anlass, funktionierende Bereiche ohne konkreten Bedarf umzubauen.

Die Produktliste unter `/admin/products` besitzt eine Datenbanksuche und
Pagination mit standardmäßig 20, maximal 50 Produkten pro Seite, z. B.
`/admin/products?query=hafer&page=0&size=20`. Alles läuft per GET und
funktioniert ohne JavaScript.

Der Lückenfilter `quality` erlaubt nur diese Werte (andere liefern HTTP 400):
`ALL` (Standard), `MISSING_BRAND`, `MISSING_COMPANY`, `MISSING_CATEGORY`,
`MISSING_SOURCES` (keine zugeordneten Quellen), `MISSING_REVIEW_DATE`
(mindestens eine zugeordnete Quelle ohne Prüfdatum) und `ANY_GAP`
(„Mindestens eine Lücke“, also eine der fünf genannten). **Bedeutungsänderung:**
`ANY_GAP` meinte früher nur „ohne Quellen oder ohne Prüfdatum“. Da importierte
OFF-Produkte meist weder Marke, Unternehmen, Kategorie noch Quelle zugeordnet
haben, trifft der Filter jetzt nahezu den gesamten OFF-Bestand. Textsuche und
Filter wirken gemeinsam in der Datenbank vor der Seiteneinteilung; Seitenlinks
erhalten den Filter. Eine Mischung aus Quellen mit und ohne Prüfdatum zählt
weiterhin als fehlendes Prüfdatum.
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

Die Admin-Stammdatenseiten (`/admin/brands`, `/admin/companies`,
`/admin/categories`, `/admin/sources`) laden je 20 Einträge; `query` und
`page` steuern Suche und Seite.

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
