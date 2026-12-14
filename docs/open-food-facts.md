# Open-Food-Facts-Daten: Modell, Import und Anzeige

Teil der Projektdokumentation von ProduktKompass. Überblick, Schnellstart und technische Schwerpunkte stehen in der [README](../README.md).

## Open-Food-Facts-Datenmodell

Open-Food-Facts-Datensätze werden an einen Katalogeintrag gekoppelt, aber in
`product_open_food_facts` getrennt von redaktionellen Produktfeldern gespeichert.
Der Barcode ist eine eindeutige Zeichenkette (keine Zahl, damit führende Nullen
erhalten bleiben); Name, Marken, Kategorien und OFF-Taxonomie-Tags, Menge,
Zutaten, Allergene/Spuren, Länder und Nutri-Score bleiben als getrennte
Quellenangaben erkennbar.
Diese Angaben werden nicht automatisch in redaktionelle Marke-, Kategorie-,
Zutaten- oder Nutri-Score-Felder kopiert.

Die Produktdetailseite kennzeichnet solche Angaben als Open-Food-Facts-
Community-Daten, verlinkt den Quelldatensatz und zeigt Importzeitpunkt und
Datenbanklizenz. **Importzeitpunkt bedeutet nicht redaktionelles Prüfdatum.**
Fehlende OFF-Angaben werden nicht als „frei von“ oder als verifizierte Aussage
interpretiert. Produktbilder werden direkt vom Browser über HTTPS von
`images.openfoodfacts.org` geladen, nicht vom Server heruntergeladen oder gespeichert.
Dabei erhält OFF die IP-Adresse des Browsers; `referrerpolicy="no-referrer"`
unterdrückt die Übermittlung der aufgerufenen ProduktKompass-Seite.
Andere Hosts, HTTP und URLs mit Zugangsdaten werden nicht als Bilder eingebettet.
Karten verwenden kleine Bilder, Details die größere Variante. Fehlende oder
nicht erreichbare Bilder erhalten einen lokalen Platzhalter.
Bildquelle und **CC BY-SA 3.0** stehen am Bild; diese Bildlizenz ist von der
Datenbanklizenz **ODbL** getrennt.

Migrationen V13 bis V19 legen dieses getrennte Modell an. Es speichert außerdem
OFF-Marken-Tags, Markeninhaber-Angaben, Verpackung, Labels, Herkunfts- und
Herstellungsort-Tags getrennt von redaktionellen Zuordnungen. Sobald ein Datensatz
mit einem Produkt verknüpft ist, wird er öffentlich mit dem Hinweis auf
Community-Daten angezeigt. Ein redaktioneller Prüfablauf ist noch nicht
implementiert. Vor einem größeren Import müssen außerdem Attribution und die
Bedingungen der OFF-Datenbanklizenz (ODbL) für die konkrete Bereitstellung
geprüft werden.

### Lokal begrenzten OFF-Testimport ausführen

Für lokale/offline Importe wird eine OFF-Exportdatei verwendet, nicht die
Such-API. OFF stellt gzip-komprimierte TSV-Exporte über die [Datenseite](https://world.openfoodfacts.org/data)
bereit; ein passender gefilterter CSV/TSV-Auszug kann dort über die erweiterte
Suche erstellt werden. Für den Import müssen mindestens `code`,
`countries_tags` und eine Namensspalte (`product_name` oder `product_name_<Sprache>`)
enthalten sein. Deutsche Produktnamen werden bevorzugt; fehlt einer, nutzt der
Importer einen vorhandenen englischen oder anderen lokalisierten Namen.
Zusätzliche OFF-Felder wie `brands_tags`, `brand_owner`, `packaging`,
`packaging_tags`, `labels_tags`, `origins_tags` und `manufacturing_places_tags`
werden übernommen, wenn die Exportdatei sie enthält. Die Datei darf als UTF-8
TSV oder gzip-komprimierte TSV vorliegen und wird gestreamt, nicht vollständig
in den Arbeitsspeicher geladen.

Der Importer prüft zusätzlich den Länder-Tag, verarbeitet höchstens die
explizit angegebene Zahl von 10.000 Eingabezeilen und speichert in
transaktionalen 100er-Batches. Die Demo-Dateninitialisierung ist in diesem
Kommando deaktiviert. Ein erneuter Lauf aktualisiert nur OFF-Rohdaten anhand
des Barcodes; redaktionelle Produktfelder, Favoriten und persönliche Tags
werden nicht überschrieben.

Beispiel für einen lokalen Lauf mit maximal 1.000 Zeilen eines für Deutschland
gefilterten Exports (PowerShell; Pfad zur heruntergeladenen Datei anpassen):

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.main-class=de.heinzdanner.produktkompass.openfoodfacts.OpenFoodFactsImportCommand" "-Dspring-boot.run.arguments=--produktkompass.open-food-facts.import.enabled=true --produktkompass.open-food-facts.import.file=$env:USERPROFILE\Downloads\off-germany.tsv.gz --produktkompass.open-food-facts.import.max-products=1000 --produktkompass.open-food-facts.import.country-tag=en:germany"
```

Der Import läuft gegen das `local`-PostgreSQL-Profil und beendet sich danach.
Die Konsole zeigt die Anzahl neu angelegter, aktualisierter und übersprungener
Datensätze. `max-products` begrenzt die gelesenen Zeilen, nicht die Anzahl
erfolgreich importierter Produkte. Vor einem größeren Gesamtexport erst mit
einem kleinen gefilterten Testauszug beginnen und Datenbankgröße sowie
Suchverhalten prüfen.

### Bilder vorhandener Produkte aus dem Gesamtexport ergänzen

Der explizite Bildmodus liest auch den vollständigen OFF-Export bis zum Ende.
Er benötigt nur `code` und mindestens eine Bild-URL-Spalte, keinen Länderfilter.
Er legt **keine Produkte** an und aktualisiert ausschließlich Bildmetadaten und
deren Einträge im zusammengeführten Quell-JSON für bereits gespeicherte Barcodes.
Namen, Marken, Labels, Nährwerte, Favoriten und Zuordnungen bleiben unverändert.
Der Zeitpunkt des letzten vollständigen Imports und dessen Originalzeile bleiben
ebenfalls unverändert; der Bildlauf behauptet keinen vollständigen Datenabgleich.
Die ursprünglichen Bildadressen bleiben im Quell-JSON nachvollziehbar, nicht
freigegebene Adressen werden protokolliert und nicht als Bildmetadaten übernommen.
Fehlende Spalten erhalten vorherige Werte; vorhandene leere Spalten löschen sie.

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.main-class=de.heinzdanner.produktkompass.openfoodfacts.OpenFoodFactsImportCommand" "-Dspring-boot.run.arguments=--produktkompass.open-food-facts.import.enabled=true --produktkompass.open-food-facts.import.images-only=true --produktkompass.open-food-facts.import.file=$env:USERPROFILE\Downloads\openfoodfacts-products.csv.gz"
```

`max-products` gilt hier ausdrücklich nicht: Die gesamte Datei wird gestreamt,
nur die vorhandenen Barcodes werden im Speicher gehalten. Beim ersten Vorkommen
eines Barcodes werden seine Bilder übernommen; weitere Vorkommen werden ignoriert.
Gespeichert wird in 100er-Transaktionen; bei einem späteren Dateifehler bleiben
bereits abgeschlossene Batches erhalten. Ein erneuter Lauf ist möglich.
Die Abschlussmeldung nennt gelesene Zeilen, gefundene Barcodes, Änderungen,
Treffer mit darstellbarem Produktbild und nicht gefundene bestehende Barcodes.
Der normale Katalogimport bleibt auf höchstens 10.000 Eingabezeilen begrenzt.

### Vollständigkeit, Schema und Update-Semantik

Der Importer kann nur Angaben übernehmen, die in der Datei enthalten sind.
Ein Export mit `brands_tags`, aber ohne `brands`, liefert beispielsweise
Taxonomie-Tags, **keinen erfundenen Markennamen**. `brand_owner` ist lediglich
eine unbestätigte OFF-Quellenangabe, keine redaktionelle Unternehmenszuordnung.
Verkaufsländer sind keine Herkunfts- oder Herstellerländer.

Vor dem ersten Batch protokolliert der Importer die Anzahl Quellspalten,
abgedeckte logische Felder und eine Warnung mit allen fehlenden optionalen
Feldern. `ImportResult.coverage` enthält zusätzlich die exakte Zuordnung zu
Quellspalten und die kritischen Felder. Kritisch sind `code`, `countries_tags`
und mindestens eine `product_name`-/`product_name_<Sprache>`-Spalte; fehlen sie,
wird vor dem Schreiben abgebrochen. Doppelte Spaltennamen werden abgelehnt.
UTF-8 mit/ohne BOM, zitierte Tabs/Zeilenumbrüche und `.tsv.gz` werden unterstützt.
Die Begrenzung zählt **logische Datensätze**, nicht physische Textzeilen.
Falsche Spaltenanzahlen brechen mit Datensatznummer ab. Bereits abgeschlossene
100er-Transaktionen bleiben bei einem späteren Dateifehler erhalten.

V17 ergänzt portable `TEXT`-JSON-Spalten:

- `source_row_json`: vollständige letzte Quellzeile, einschließlich unbekannter
  Spalten, Leerwerte und unveränderter Zeichenketten.
- `merged_source_json`: Union aller seit V17 gesehenen Quellspalten; nur
  tatsächlich gelieferte Spalten werden ersetzt.
- `metadata_json`: typisierte normalisierte Metadaten einschließlich
  `BigDecimal`-Nährwerten, Integer-NOVA, UTC-Zeitpunkten und sicheren Bild-URLs.
  Die API liefert sie unter `openFoodFactsData.metadata`; Rohzeilen werden nicht
  standardmäßig in öffentlichen Antworten mitgeliefert.

Häufige Felder (Portionsgröße, NOVA, Nutri-Score-Punktzahl, Vollständigkeit,
OFF-Anlagedatum) haben außerdem eigene typisierte Datenbankspalten. Die beiden
Dezimalspalten verwenden `NUMERIC(12,4)` (gerundet, zu große Werte dort `NULL`);
Originalgenauigkeit bleibt in Rohdaten und normalisierten Metadaten erhalten.

**Fehlende Spalte = vorhandenen Wert behalten. Vorhandene leere Spalte =
Angabe löschen.** Bei Alias-/Sprachgruppen gilt diese Regel für das logische
Feld: ist mindestens ein Alias vorhanden, wird dessen aktueller Wert verwendet
(auch wenn alle gelieferten Aliase leer sind). Andere Rohspalten bleiben in
der Union erhalten; ältere Aliaswerte werden nicht als neue Angabe ausgegeben.
Nährwerte werden je Quellspalte separat aktualisiert; keine Umrechnung oder
Mischung zwischen 100 g, 100 ml, Portionen, zubereitet/unzubereitet oder Quellen.
Ungültige numerische Werte/Datumswerte werden normalisiert `NULL`, bleiben aber
verlustfrei in den Rohdaten. Name/Barcode müssen pro importierter Zeile gültig
sein; unbrauchbare Zeilen werden übersprungen. Bestehende redaktionelle Namen,
Marken, Unternehmen, Kategorien, Bewertungen, Favoriten und Tags bleiben erhalten.
Neu angelegte Produkte bekommen nur einen Katalognamen und getrennte OFF-Daten.

### Exakt unterstützte OFF-Zuordnungen

Kommagetrennte Tagwerte bleiben als Rohwerte erhalten und werden nie zu
redaktionellen Stammdaten umgedeutet. OFF-Label-Tags haben zusätzlich einen
eigenen Quellenkatalog (siehe unten); die lesbare Anzeige entsteht erst beim Lesen.
Die folgenden Aliase sind in Prioritätsreihenfolge aufgeführt; verwendet wird
der erste nichtleere Wert. `_*` bedeutet alphabetisch sortierte Sprachvarianten.

| Normalisiertes Feld | OFF-Spalten |
| --- | --- |
| Produktname | `product_name_de`, `product_name`, `product_name_en`, `product_name_*` |
| Zutaten | `ingredients_text_de`, `ingredients_text`, `ingredients_text_en`, `ingredients_text_*` |
| Allgemeine Bezeichnung | `generic_name_de`, `generic_name`, `generic_name_en`, `generic_name_*` |
| Marken / Marken-Tags / Inhaber | `brands` / `brands_tags` / `brand_owner` |
| Kategorien / Kategorie-Tags | `categories` / `categories_tags` |
| Menge / Portionsgröße | `quantity` / `serving_size` |
| Verpackung / Verpackungs-Tags | `packaging` / `packaging_tags` |
| Verpackungstext | `packaging_text_de`, `packaging_text`, `packaging_text_en`, `packaging_text_*` |
| Allergene / Allergen-Tags | `allergens` / `allergens_tags` |
| Spuren / Spuren-Tags | `traces` / `traces_tags` |
| Länder / Länder-Tags | `countries` / `countries_tags` |
| Labels / Label-Tags | `labels` / `labels_tags` |
| Herkunft | `origins`, `origin_de`, `origin_en`, `origin_*` |
| Herkunfts-Tags / Herstellungsorte / deren Tags | `origins_tags` / `manufacturing_places` / `manufacturing_places_tags` |
| Geschäfte / Kauforte | `stores`, `stores_tags` / `purchase_places` |
| Zusatzstoffe / Zutatenanalyse | `additives_tags` / `ingredients_analysis_tags` |
| Qualität | `data_quality_tags`, `data_quality_errors_tags`, `data_quality_warnings_tags` |
| Datenquellen / Ersteller | `data_sources` / `creator` |
| Nutri-Score-Grad | `nutrition_grade_fr`, `nutriscore_grade`, `off:nutriscore_grade` |
| Nutri-Score-Punktzahl | `nutriscore_score`, `nutrition-score-fr_100g` |
| NOVA / Vollständigkeit | `nova_group` / `completeness` |
| Umweltgrad | `environmental_score_grade`, `ecoscore_grade` |
| Sprache | `lang`, `lc` |
| OFF geändert / angelegt / geprüft | `last_modified_t`, `last_modified_datetime` / `created_t`, `created_datetime` / `last_checked_t`, `last_checked_datetime` |
| Hauptbild / Front / Zutaten / Nährwerte / Verpackung | `image_url` / `image_front_url` / `image_ingredients_url` / `image_nutrition_url` / `image_packaging_url` |

Zeitpunkte akzeptieren Unix-Sekunden oder ISO-Instant im portablen Jahresbereich
1–9999 und werden als UTC geführt; OFF-Änderungszeit ergibt zusätzlich die Quellenrevision. Bild-URLs
akzeptieren ausschließlich absolute HTTP(S)-URLs mit Host ohne Zugangsdaten.
Zusätzlich werden `image_[front_|ingredients_|nutrition_|packaging_][small_|thumb_]url`
und flache `selected_images.<front|ingredients|nutrition|packaging>.<display|small|thumb>.<zweistellige Sprache>`
als Bildadressen unterstützt. Keine URL wird während des Imports aufgerufen.

Nährwerte: klassische `<Nährstoff>_100g` und `<Nährstoff>_serving` mit
`<Nährstoff>_unit`/`<Nährstoff>_modifier` sowie das neuere flache Format
`nutrition.input_sets.<Quelle>.<Zubereitung>.<Basis>.nutrients.<Nährstoff>.value`
mit benachbarten `.unit`/`.modifier`. Der Schlüssel der API-Map bleibt die
vollständige Wertspalte. Kein Raten fehlender Einheiten, keine Ableitung von
Makronährstoffen, Nutri-Score oder Herkunft. `nutrition-score*` wird nicht als
Nährstoff behandelt. Produzentenangaben wie `nutriscore_grade_producer` werden
nicht mit berechneten OFF-Bewertungen gleichgesetzt; sie bleiben in Rohdaten.
Andere Felder (z. B. detaillierte Verpackungskomponenten oder bisher unbekannte
Nährwertstrukturen) bleiben ebenfalls in Rohdaten, sind aber nicht automatisch
als typisierte UI-Felder verfügbar.

Der lokal untersuchte gefilterte Export mit 1113 Spalten enthält moderne
Nährwert-Eingabesätze und `brands_tags`, jedoch **keine Bild-URLs und keine
OFF-Anlage-/Änderungszeitpunkte**. Diese kann auch ein erneuter Import nicht
ergänzen. Ein entsprechend umfangreicherer OFF-Export ist dafür erforderlich.
Der aktuelle Export liefert den Nutri-Score-Grad in `off:nutriscore_grade`; nach
Ergänzung dieses Alias wurde der lokale Bestand einmal erneut importiert.

### Anzeige-Normalisierung von OFF-Werten

`OpenFoodFactsTags` (reine Funktionen), `OpenFoodFactsView` und `ProductDisplay`
bilden die gemeinsame Darstellungsschicht für Katalogkarten, Favoriten,
Detailseite und API. Gespeicherte OFF-Rohwerte bleiben unverändert und weiterhin
in den bisherigen Feldern sichtbar.

- **Herkunft:** alle normalisierten Werte tragen `provenance =
  OPEN_FOOD_FACTS_UNVERIFIED` (bestehender API-Wert). Die Oberfläche nutzt kleine
  „OFF“-Quellenmarker statt wiederholter Warntexte.
- **Gleichwertige Darstellung:** App- und OFF-Angaben sind nicht unabhängig
  geprüft; App-Autorschaft ist kein Prüfsiegel. Unterschiedliche Werte werden
  nebeneinander gezeigt, gleiche Werte nur einmal. `ProductDisplay` behält seine
  `off*Fallback`-Feldnamen aus Kompatibilitätsgründen, enthält darin nun aber
  auch abweichende OFF-Werte bei vorhandenen App-Werten. Rohdaten und bestehende
  Provenienz-/Prüfstatusfelder bleiben unverändert.
  Labels nutzen dieselbe Gestaltung; ein kleines „OFF“ mit zugänglicher
  Quellenangabe und Tooltip kennzeichnet ihre Herkunft. Einfache äquivalente
  Labels werden dedupliziert, spezifische Siegel bleiben erhalten.
  Es werden keine Marken-, Unternehmens- oder Inhaberverknüpfungen erzeugt.
- **Marken:** OFF-Feld `brands`, falls vorhanden; sonst `brands_tags` ohne
  gültiges Sprachpräfix (ISO-639-1 oder `xx:`), z. B. `xx:Barilla` → `Barilla`.
  Slugs wie `xx:la-baleine` bleiben `la-baleine`; Groß-/Kleinschreibung,
  Leerzeichen oder Apostrophe werden nicht rekonstruiert. Mehrere Marken bleiben
  getrennt; nur exakte Dubletten ohne Beachtung der Großschreibung entfallen.
- **Labels/Allergene/Verpackung:** nur bekannte, exakt gleiche Tags werden
  übersetzt (z. B. `en:no-gluten` → „Ohne Gluten“, `en:organic` → „Bio“).
  Unbekannte Label-Tags werden ohne gültiges Sprachpräfix und mit Leerzeichen
  statt Bindestrichen/Unterstrichen angezeigt; der Rohtag bleibt im
  `title` bzw. auf der Detailseite mit „nicht übersetzt“ sichtbar. Verpackungs-
  einträge werden nicht zusammengeführt (`en:glass` und `de:verre` bleiben zwei
  Einträge).
- **Menge/Nutri-Score:** einfache Mengen wie `380ml` werden als `380 ml`
  gezeigt, alles andere unverändert. OFF-Grade `a`–`e` werden `A`–`E`,
  `not-applicable` → „nicht anwendbar“, `unknown` → keine Angabe.
- **Gluten/Laktose-Hinweise:** nur aus vorhandenen OFF-Labels, Allergen- und
  Spuren-Tags. Ein Gluten-frei-Label zusammen mit dem Allergen `en:gluten` wird
  in der API weiterhin als Widerspruch geführt. Die Oberfläche zeigt beide
  Angaben mit Herkunft statt einer Alarmmeldung. Milch neben „ohne Laktose“
  gilt nicht als Widerspruch. Fehlende Allergenangaben werden nie als „frei von“
  gedeutet. Der gemeinsame Quellenbereich verweist auf die aktuelle Verpackung.

### OFF-Labelkatalog und kompakte Anzeige

V18 legt `off_labels` und `product_off_labels` an. V19 übernimmt alle bereits
gespeicherten `label_tags`, auch von Produkten außerhalb der aktuellen Importdatei.
`canonical_tag` ist global eindeutig und enthält den vollständigen OFF-Tag samt
Sprachpräfix; `locale_key` enthält das Präfix (ohne Präfix: `xx`). Nur umgebende
Leerzeichen, leere Listeneinträge und exakt gleiche Tags werden entfernt.
`en:organic`, `de:organic` und `EN:organic` bleiben verschiedene Identitäten;
Übersetzungen und redaktionelle `ProductLabel` werden nicht zusammengeführt.
Der Katalog bewahrt auch früher empfangene, inzwischen nicht mehr zugeordnete Tags.

Jeder Import lädt den benötigten Katalog einmal je 100er-Batch, legt nur fehlende
Tags an und synchronisiert die Produktverknüpfungen mit den aktuellen OFF-Tags.
Eine fehlende `labels_tags`-Spalte erhält Zuordnungen; eine explizit leere
Spalte entfernt sie. Wiederholte lokale Importe ergänzen den Katalog auch für
bereits vorhandene Produkte, ohne Dubletten oder Änderungen redaktioneller Daten.
Die Detail-API ergänzt `openFoodFactsData.catalogLabels` um stabile `id`,
`canonicalTag`, `localeKey`, Anzeigename und ungeprüfte OFF-Provenienz;
die bisherigen Rohfelder und normalisierten Listen bleiben kompatibel.
`GET /api/v1/products/off-labels?page=0&size=20` liefert den vollständigen
Quellenkatalog alphabetisch nach exaktem Tag paginiert (`size`: 1–50).
Welche Labels die Tag-Suche als eigene Option anbietet, steuert
`off_labels.visibility` (V35) mit der Admin-Seite `/admin/off-labels`; siehe
`docs/katalog-und-redaktion.md`. Der Quellenkatalog der API bleibt vollständig.

### OFF-Markenkatalog für die Tag-Suche

V36 legt `off_brands` und `product_off_brands` an. V37 übernimmt vorhandene
Marken aus `brand_tags` bzw. `brands`. Import und Migration verwenden dieselbe
Identität: Sprachpräfix entfernen, kleinschreiben, Akzente vereinheitlichen und
Leerzeichen bzw. Trennzeichen in Bindestriche umwandeln. Ein passender Name aus
`brands` hat Vorrang vor der Darstellung aus dem Tag. Fehlen Marken-Tags, liefert
`brands` auch die Zuordnung. Der Import ersetzt die Produktverknüpfungen anhand
der aktuellen Markenfelder; fehlende Spalten bleiben unverändert, explizit leere
Felder werden geleert. Produktzahlen und Tag-Treffer verwenden die
Zuordnungstabelle statt der Rohfelder.

V38 ergänzt `brands.company_id` sowie `off_brands.brand_id` und
`off_brands.mapping_source` (`MANUAL`, `AUTO` oder leer). V39 ordnet jede OFF-Marke,
deren normalisierter Name genau einer redaktionellen Marke entspricht, automatisch
zu (`AUTO`); mehrdeutige Namen und bestehende Entscheidungen bleiben unverändert.
Die Tag-Suche nutzt danach nur noch die gespeicherte Zuordnung, keinen impliziten
Namensabgleich. Der Import ordnet neu angelegte OFF-Marken mit exakt gleichem
normalisierten Namen ebenso automatisch zu (Audit `AUTO_MAP`) und überschreibt
bestehende Zuordnungen nie. Beim Anlegen einer redaktionellen Marke werden
bestehende, noch nie zugeordnete gleichnamige OFF-Marken zugeordnet; beim
Umbenennen ändert sich nichts. Gepflegt wird die Zuordnung unter
`/admin/off-brands` (siehe `docs/katalog-und-redaktion.md`).

Zugeordnete OFF-Marken zählen zur redaktionellen Marke (Quelle „Redaktion / OFF“)
und erscheinen nicht mehr als eigener Chip. Nicht zugeordnete
OFF-Marken werden in der Standardliste ab `produktkompass.off-labels.min-products`
Produkten angeboten (Standard 3). „Tags finden“ durchsucht bei einer Eingabe auch
OFF-Marken und OFF-Labels unter der Schwelle; redaktionelle Sichtbarkeitsregeln
und der Ausschluss technischer Labels gelten weiterhin. Das funktioniert
gleichermaßen mit und ohne JavaScript.
Bereits gewählte OFF-Marken unter der Schwelle bleiben nutzbar,
solange noch ein Produkt zugeordnet ist. Gespeicherte oder per URL gewählte
`offbrand:<tag>` einer inzwischen zugeordneten OFF-Marke werden auf `brand:<id>`
umgeschrieben. `brand_owner` erzeugt keine Unternehmenszuordnung.

### Kompakte OFF-Anzeige

Katalog-, Favoriten-, Marken-, Unternehmens- und Ähnlichkeitskarten zeigen
standardmäßig höchstens drei ausgewählte
OFF-Labels: Gluten/Laktose, vegan, Bio, vegetarisch und ohne Zuckerzusatz in
dieser Priorität. Pro entsprechender Kategorie erscheint nur ein OFF-Tag; eine
bereits identisch angezeigte Angabe wird dort nicht wiederholt.
`produktkompass.open-food-facts.cards.max-labels` ist auf 1–4 konfigurierbar.
Unbekannte Tags und Recycling-/Nutri-Score-Labelketten werden nicht als zusätzliche
Kartenlisten ausgegeben. Distinkte Marken bleiben auch auf Karten sichtbar.
Alle Daten bleiben in Details/API erhalten. Die Detailseite zeigt OFF-Labels
weiterhin inline, nicht in einem separaten Label-Abschnitt. Umfangreiche Produkt-,
Quellen-, Nährwert- und Bildangaben sowie OFF-Attribution und ODbL-Link sind im
standardmäßig geschlossenen Bereich „Datenquellen und Herkunft“ gruppiert.

### Fehlerhafte Produktdaten melden

`GET /products/{id}/report` und `POST /products/{id}/report` sind ohne Anmeldung
zugänglich; POST benötigt weiterhin ein gültiges CSRF-Token. Der Link steht auf
der Produktdetailseite. Erforderlich ist eine Beschreibung (1–2000 Zeichen,
nicht nur Leerraum); betroffenes Feld und Datenbestand (`APP_CATALOG` /
`OPEN_FOOD_FACTS`) sind optionale, begrenzte Auswahllisten. Es werden keine
Kontaktdaten, Nutzerkennung oder IP-Adresse mit einer Meldung gespeichert.
Das Formular bittet ausdrücklich darum, keine personenbezogenen Daten einzugeben.
Es gibt keine automatische Produktänderung und keinen öffentlichen Melde-Feed.
Nach erfolgreichem POST erfolgt eine Weiterleitung mit Bestätigung.

V20 legt `product_reports` separat von redaktionellen Bewertungen an: Produkt,
Beschreibung, Feld, Datenbestand, Eingangszeit und Status (`OPEN`, `REVIEWED`,
`CLOSED`). Bei expliziter Produktlöschung werden zugehörige Meldungen wie andere
produktgebundene Daten mit gelöscht. `/admin/reports` ist für `ADMIN` und
`EDITOR` erreichbar, nach Status filterbar und paginiert (1–50 pro Seite).
CSRF-geschützte Statusänderungen speichern Bearbeiter und Bearbeitungszeit sowie
einen Audit-Eintrag ohne Meldungstext. Sie ändern keine Produktdaten.
Es gibt derzeit keine anonyme Ratenbegrenzung; eine spätere Begrenzung sollte
ohne dauerhafte Erfassung von Reporter-Identifikatoren erfolgen.

`ProductReportMigrationTest` prüft Migration und Constraints mit H2. Der optionale
PostgreSQL-Test verwendet `PRODUKTKOMPASS_TEST_PG_URL`, `PRODUKTKOMPASS_TEST_PG_USER`
und `PRODUKTKOMPASS_TEST_PG_PASSWORD`. Er wendet ausstehende Migrationen an und
validiert Checks, Fremdschlüssel und Löschkaskade mit anschließend zurückgerollten
Testdatensätzen; vorhandene Produktdaten werden nicht geändert.

### Filtersemantik

- `brandId` findet App-Markenzuordnungen und passende OFF-Marken: Der Name der
  ausgewählten Marke wird ohne Beachtung der Groß-/Kleinschreibung als ganzer
  Eintrag in `brands` oder als Bindestrich-Slug in `brands_tags` verglichen.
  Das erzeugt keine neuen Zuordnungen oder Unternehmensbeziehungen.
  Die Freitextsuche berücksichtigt ebenfalls beide Datenquellen (`name`/`query`; Teilwortsuche in
  `brands`, `brands_tags`, `brand_owner`; Leerzeichen treffen zusätzlich
  Bindestrich-Slugs, z. B. „la baleine“).

- `label` filtert standardmäßig ausschließlich redaktionelle Labels. Mit
  `includeOpenFoodFactsLabels=true` (Web-Checkbox und Such-API) treffen
  zusätzlich exakt äquivalente OFF-Tags, z. B. `GLUTEN_FREE` ↔ `en:no-gluten`,
  `en:certified-gluten-free`, `en:dzg-gluten-free`, `en:crossed-grain-trademark`.
  `ALCOHOL_FREE` entspricht den expliziten OFF-Labels `en:alcohol-free`/`en:no-alcohol`,
  `CAFFEINE_FREE` den Labels `en:caffeine-free`/`en:no-caffeine`.
- Freitext findet bekannte Labels auch über deutsche Anzeigenamen und
  Synonyme ab drei Zeichen („glutenfrei“, „ohne gluten“, „bio“, „vegan“).
- `nutritionGrade` filtert weiterhin nur den redaktionellen Nutri-Score.

Produktkarten haben eine einheitliche Höhe und feste Bereiche für Kopf, Bild,
Eigenschaftslabels, Details/Nutri-Score und Aktionen. Titel zeigen höchstens zwei Zeilen;
der vollständige Titel bleibt im Tooltip und auf der Detailseite sichtbar.
Eine Marke erscheint einzeilig, weitere sind über „+N“ mit Tooltip und Link
zu allen Marken erreichbar. Zwischen Bild und Details stehen ausschließlich Labels,
einschließlich vorhandener Glutenfrei-, Laktosefrei-, Alkoholfrei- und Koffeinfrei-Labels.
Mengen, weitere Namen, Unternehmen und Allergen-/Spurenhinweise stehen auf der
Detailseite. Spuren oder fehlende Zutaten erzeugen niemals ein „frei von“-Label.
Die Detailseite gruppiert Inhaltslabels in fünf Feldern: Gluten, Laktose,
Alkohol, Koffein und Palmöl. Passende App- und OFF-Labels stehen direkt im
jeweiligen Feld und nicht nochmals unter den allgemeinen Labels.
`PALM_OIL_FREE` („Ohne Palmöl“) ist auch als App-Label und Filter verfügbar;
das entsprechende OFF-Label ist `en:no-palm-oil`.
Unbekannte App-Werte werden nicht als `UNKNOWN` angezeigt: Bei vorhandenen
Labels oder Spuren stehen diese Angaben im Feld, sonst „Keine Angabe“.
Bekannte App-Werte und abweichende Allergen-/Spurenhinweise bleiben sichtbar.
Palmölfreiheit wird nicht aus fehlenden Zutaten abgeleitet.
Lange Labellisten scrollen innerhalb ihres Bereichs,
ohne die Kachel zu vergrößern. Fehlende Bilder, Bildnachweise oder Bewertungen
verschieben die übrigen Bereiche nicht. Bilder nutzen die feste Bildfläche proportional
mit `object-fit: contain`: vollständig sichtbar, unverzerrt und ohne Beschnitt.
Formatbedingte freie Ränder sind beabsichtigt.
Der Nutri-Score steht als kompakte A–E-Farbskala rechts neben „Details“.
Die aktive Stufe ist zusätzlich durch Größe und Umrandung hervorgehoben.
Hover und Tastaturfokus zeigen die deutsche Erklärung und Datenquelle;
Screenreader erhalten dieselben Angaben. Abweichende App-/OFF-Werte bleiben
als zwei Skalen sichtbar, gleiche Werte erscheinen einmal. Unbekannte Werte
erhalten keine erfundene Bewertung; „nicht anwendbar“ bleibt eine Textangabe.
