# Einkaufsliste, Händlerlisten und Mealie-Rezeptideen

Teil der Projektdokumentation von ProduktKompass. Überblick, Schnellstart und technische Schwerpunkte stehen in der [README](../README.md).

## Persönliche Einkaufsliste

Die Oberfläche nennt `/cart` „Einkaufsliste“ und gespeicherte händlerspezifische
Listen „Händlerlisten“. Technische Namen, Pakete, Klassen und URLs bleiben
unverändert. `/account` ist über „Mein Konto“ erreichbar; der Benutzername steht
in dessen Übersicht, nicht im Navigationslink oder dessen ARIA-Label.

Der öffentliche Produktkatalog bietet ohne Anmeldung ein Suchfeld und eine
Kategorieauswahl. „Suchen“ sendet die Auswahl per GET an `/products` und startet
auf Seite 1; Suchtext und Kategorie bleiben in Ergebnis- und Seitenlinks erhalten.
Die Suchsteuerung enthält Suchfeld, Kategorieauswahl und Tag-Zonen.
Der Suchbutton steht darunter; „Suche zurücksetzen“ ist ein Textlink.
Die Auswahl enthält nur deutsche Katalogkategorien. Der Filter berücksichtigt
direkte Produktzuordnungen und explizit zugeordnete OFF-Kategorien gemeinsam.
Es werden ausschließlich Katalognamen/IDs geladen, nicht der Produktbestand.
Suchtext leeren und „Alle Kategorien“ auswählen hebt
die sichtbaren Suchbedingungen auf. Der frühere
umfangreiche Filterblock bleibt entfernt; zusätzliche URL- und API-Filter bleiben
verfügbar und werden beim Absenden der Suche beibehalten.
Bei angemeldeten Benutzern stehen
passende eigene Favoriten im Katalog und in der Suche der Einkaufsliste zuerst, bereits
vor der Seiteneinteilung. Beide Suchwege verwenden dieselbe Wortlogik und
Textrelevanz: Alle Suchwörter müssen vorkommen, dürfen aber unterschiedliche
Felder treffen (z. B. „Bio Schokolade“: Bio-Label und Produktname).
Groß-/Kleinschreibung, Wortreihenfolge und zusätzliche Leerzeichen verhindern
solche Treffer nicht; `%` und `_` werden als wörtliche Zeichen gesucht.
Nach den Favoriten entscheidet die Textrelevanz: exakter Produktname (App oder OFF),
Namensanfang, zusammenhängender Text im Namen, Anzahl der Suchwörter im Namen
und anschließend in der Marke. Produktname und ID lösen Gleichstände stabil auf.
Ohne Suchtext bleibt die alphabetische Reihenfolge innerhalb der Favoritenpriorität.
Persönliche Tag-Bevorzugungen und Ausschlüsse stehen nur in der Einkaufsliste zur Verfügung;
der Tag-Boost liegt dort zwischen Favoritenpriorität und Textrelevanz.
Suchbedingungen und harte Ausschlüsse gelten weiterhin auch für Favoriten.
Gäste können öffentliche Tags ohne Speicherung im Benutzerkonto verwenden.

Produktkarten verwenden ein einheitliches Paket-SVG für fehlende oder nicht
ladbare Bilder und den Textlink „Details →“. Das Herz rechts unten im Bild
zeigt den Favoritenstatus: Umriss = nicht gespeichert, ausgefüllt = gespeichert.
Es ist per Tastatur bedienbar und nennt Produkt, Aktion und Zustand für
Screenreader. Die bisherigen CSRF-geschützten POST-Formulare und Weiterleitungen
werden weiterverwendet; Gäste werden zur Anmeldung geführt. Mit JavaScript wird das
Herz ohne Seitenwechsel umgeschaltet; in der Favoritenansicht von „Meine Sammlungen“
verschwindet die entfernte Karte sofort. Ohne JavaScript leitet das Hinzufügen fest
zum Katalog und das Entfernen fest zu `/collections` weiter; Redirect-Ziele werden nicht aus Request-Parametern übernommen. Dieselbe Darstellung gilt
für Katalog, Meine Sammlungen, Suchergebnisse der Einkaufsliste und weitere Produktansichten.
Die Kartenspalten richten sich nach dem tatsächlich verfügbaren Platz im
jeweiligen Bereich, damit auch neben der Tag-Suche keine zu schmalen Karten entstehen.

OFF-Kategorien bleiben wörtliche, ungeprüfte Herkunftsangaben.
Unter `/admin/category-mappings` können ADMIN und EDITOR Begriffe
einer Katalogkategorie zuordnen, ändern oder durch „Nicht zugeordnet“ entfernen.
Die Seite ist eine Tabelle (OFF-Begriff, Anzahl Produkte, Katalogkategorie) mit
einem gemeinsamen „Änderungen speichern“ je Seite; nur geänderte Zeilen werden
übernommen (Details in `docs/katalog-und-redaktion.md`).
Die Liste ist durchsuchbar, nach Name oder Anzahl Produkte sortierbar und auf
20 Einträge pro Seite begrenzt.
„Nur nicht zugeordnet“ zeigt ausschließlich OFF-Begriffe ohne Zuordnung.
Der Filter ist mit der Textsuche kombinierbar und bleibt beim Blättern und
Speichern erhalten; neu zugeordnete Begriffe verschwinden aus dieser Auswahl.
Änderungen sind CSRF-geschützt, werden mit Bearbeiter auditiert und wirken
sofort auf Web- und API-Kategoriefilter. Produktdaten bleiben unverändert.
V26/V27 legen die Zuordnungstabelle und eine konservative Startauswahl an,
darunter `Chocolats noirs` und `nl:Chocolade` unter „Süßwaren und Schokolade“.
Fehlende deutsche Basiskategorien für diese Startauswahl werden angelegt.
Unklare Sammelbegriffe wie `nl:Koeken/Chocolade/Snoep` bleiben zunächst
unzugeordnet und können nach redaktioneller Entscheidung zugeordnet werden.
Keine automatische Übersetzung, Teilwortzuordnung oder Vererbungsannahme.

V28 erweitert diese Startliste um eine recherchierte, explizite Zuordnung
für **721 der 867** zum Recherchezeitpunkt vorhandenen OFF-Kategorieeinträge.
Im lokalen Bestand nach Anwendung: 721 zugeordnet (rund 83 %), 146 offen;
vorher waren 27 zugeordnet. Dies ist eine Bestandsaufnahme vom 28.10.2026,
kein dauerhaft garantiertes Verhältnis bei weiteren Importen.
Grundlage sind die mehrsprachigen Namen, Synonyme und Elternbeziehungen der
[offiziellen OFF-Kategorietaxonomie](https://github.com/openfoodfacts/openfoodfacts-server/blob/6c4d573a1cc6a28cacb07cfb674024bad28531e8/taxonomies/food/categories.txt)
(Revision `6c4d573a1cc6a28cacb07cfb674024bad28531e8`, Recherche 28.10.2026).
OFF beschreibt diese Hierarchie in seiner
[Taxonomie-Dokumentation](https://github.com/openfoodfacts/openfoodfacts-server/blob/6c4d573a1cc6a28cacb07cfb674024bad28531e8/taxonomies/README.md).
Die Liste liegt nachvollziehbar in
`src/main/resources/db/data/off-category-mappings-v28.tsv`: deutsche Zielkategorie,
exakter vorhandener OFF-Wert sowie Taxonomiebegriff bzw. Hinweis auf eine
zusätzlich geprüfte Schreibvariante. Die Taxonomie selbst wird nicht mitgeliefert.

Die Hierarchie diente nur als Recherchehilfe; zur Laufzeit werden weiterhin
exakte, explizit gespeicherte Zuordnungen verwendet. Bei mehreren möglichen
Gruppen wurden spezifische Begriffe bevorzugt (z. B. Haferdrink als
Milchalternative, Dosentomaten als Konserve, gefrorene Kräuter als Tiefkühlprodukt).
Generische Angaben wie „pflanzliche Lebensmittel“, „Lebensmittel“,
„Lebensmittelgeschäft“ oder „gesalzen“ erhalten keine beliebige Fachkategorie.
Für Fleisch, Fisch, Öle und manche Aufstriche fehlt eine passende vorhandene
Kataloggruppe; auch diese Begriffe bleiben zunächst offen.

V28 überschreibt keine bereits vorhandene Zuordnung und protokolliert je
Zielkategorie die tatsächlich ergänzte Anzahl als SYSTEM-Aktion im Audit-Log.
Die TSV-Datei ist Bestandteil der Flyway-Prüfsumme; nach Anwendung nicht ändern,
sondern weitere Datenänderungen im Admin-Bereich oder über neue Migrationen
vornehmen. Die Abdeckung bezieht sich auf Kategoriebegriffe, nicht auf den
Anteil korrekt eingeordneter Produkte oder eine redaktionelle Produktprüfung.

V29 ergänzt die vier bislang fehlenden deutschen Gruppen „Fleisch und
Wurstwaren“, „Fisch und Meeresfrüchte“, „Öle und Fette“ sowie „Aufstriche und
Konfitüren“. Die erneute Prüfung derselben offiziellen Taxonomierevision
ergab 53 weitere genaue Begriffe, dokumentiert in
`src/main/resources/db/data/off-category-mappings-v29.tsv`.
Nach Anwendung im lokalen Bestand: **774 von 867** Kategoriebegriffen
zugeordnet (rund 89 %), **93 offen**, Stand 28.10.2026.
Beispiele: `en:bacon`, `Tonijn`, `en:vegetable-oils` und
`Beurres de cacahuètes`. Vorhandene Kategorien und Zuordnungen bleiben
erhalten; neu angelegte Kategorien und tatsächlich ergänzte Zuordnungen
werden als SYSTEM-Aktionen auditiert. Auch diese Datei gehört zur
Flyway-Prüfsumme und wird nach Anwendung nicht verändert.
Breite Begriffe wie `en:fruit-preserves` sind nicht automatisch Konfitüren
(sie können auch andere Obstkonserven umfassen); Fleischalternativen
werden nicht als Fleisch eingeordnet. Solche offenen Begriffe erfordern
eine weitere fachliche Entscheidung, nicht bloß eine Übersetzung.
Ein Filter trifft einen vollständigen, getrimmten Eintrag, keine Teilwörter.
Die Webauswahl verwendet `categoryId=off:<Originaleintrag>`; numerische
`categoryId`-Links bleiben Katalogfilter. Die Such-API akzeptiert zusätzlich
`offCategory=<Originaleintrag>` (mit `categoryId` zusammen als UND-Filter).
V24/V25 legen den OFF-Kategorieindex an und befüllen ihn aus vorhandenen Daten.
Künftige Importe aktualisieren ihn beim Setzen der beiden OFF-Kategoriefelder,
auch wenn ein Feld geleert wird. Redaktionelle Zuordnungen bleiben unberührt.
Die öffentliche Auswahl lädt nur die Katalogkategorien; OFF-Begriffe
ohne Zuordnung bleiben über die Freitextsuche und den exakten OFF-Filter auffindbar.

Der Einkaufslistenbereich trennt HTTP/Session-/Model-Aufgaben (`CartController`),
Anwendungsabläufe (`CartService`, `CartSearchService`, `CartSearchPreferences`)
und JDBC-Datenzugriff (`CartRepository`, `CartSearchPreferencesRepository`).
`CartTagCatalog` übernimmt Tag-Katalog, Aliasauflösung und Auswahlvalidierung;
`CartSearchSpecifications` kapselt Filter und Ranking. `TagState` definiert die
Zustände zentral; HTML, JavaScript und gespeicherte Werte bleiben kompatibel.
Das Speichern einer Tag-Auswahl validiert nur die Tags und führt keine Produktsuche
aus. Transaktionen und die benutzerbezogenen Sperren bleiben auf Service-Ebene wirksam.

Angemeldete Benutzer können Produkte dauerhaft in ihrer Einkaufsliste speichern.
Unter den Favoriten wechselt das Panel zwischen „In die Einkaufsliste“, einem
Entfernen-Symbol bei Menge 1 und Minus/Menge/Plus bei größeren Mengen.
Änderungen werden ohne Seitenwechsel gespeichert; Fehler und abgelaufene
Sitzungen werden im Panel angezeigt. Ohne JavaScript funktionieren dieselben
POST-Formulare mit Weiterleitung zur Einkaufslistenübersicht `/cart`.
Nicht angemeldete Benutzer sehen kein Panel und keinen reservierten Leerraum.

Migration V21 speichert je Benutzer/Produkt eine positive Ganzzahl mit eindeutigem
Schlüssel und Löschkaskaden. Änderungen sind authentifiziert, CSRF-geschützt und
werden pro Benutzer transaktional serialisiert, damit parallele Klicks keine
Mengen verlieren. Der Besitzer wird ausschließlich aus der Anmeldung ermittelt.
Menge 0 entfernt den Eintrag. Die Einkaufsliste bleibt nach Abmeldung erhalten.
Sie ist kein Bestell- oder Bezahlprozess.

Die Einkaufslistenübersicht enthält links die Artikel, in der Mitte das Suchfeld
mit der Tag-Suche direkt darunter und rechts die serverseitig paginierten
Produkttreffer (12 je Seite). Die Treffer scrollen eigenständig. Bei weniger Platz
stehen sie unter Einkaufsliste und Suchsteuerung; auf kleinen Bildschirmen stehen
alle drei Bereiche untereinander.
Mengenänderungen synchronisieren Einkaufsliste und Trefferkarten ohne Seitenwechsel.
Die linke Spalte bleibt auf größeren Bildschirmen sticky und ist etwa 260–300 px breit.
Pro Artikel stehen der auf zwei Zeilen begrenzte Name (vollständig als Tooltip)
und ein kompakter Stepper mit mindestens 40 px hohen Buttons nebeneinander.
„Meine Einkaufsliste (n)“ zählt unterschiedliche Produkte, nicht die Summe ihrer Mengen;
Anzahl, Leerzustand und Aktionen werden auch nach JavaScript-Änderungen aktualisiert.
Bei Menge 1 erscheint nur der Mülleimer, ab Menge 2 nur Minus im linken Stepper-Button.
Im leeren Zustand steht „Noch leer. Such rechts nach Produkten und füge sie mit + hinzu.“
Aktionen sind ausgeblendet; der frühere Bestellhinweis entfällt.
Sonst ist „Händlerliste erstellen“ die einzige Hauptaktion.
Darunter führen Textlinks zu konfigurierten Rezeptideen und, bei vorhandenen eigenen
Listen, „Gespeicherte Händlerlisten (n)“ zu `/account#einkaufslisten`.
Auch oben auf `/cart/retailer-list` erscheint „Gespeicherte Händlerlisten“ nur bei eigenen Listen.
Serverseitige Darstellung und CSRF-geschützte POST-Formulare unterstützen dieselben
Zustände ohne JavaScript.

Die einklappbare **Tag-Suche** unterscheidet bevorzugte, neutrale und ausgeschlossene
Tags. In der Einkaufsliste und im Gäste-Katalog gibt es über „Verfügbare Tags“
die Ansichten **Labels | Marken | Unternehmen** (Standard: Labels).
Die Ansicht bleibt beim Suchen und Blättern erhalten; ohne JavaScript wechselt
sie per `tagView=labels|brands|companies` und behält die angewendeten Filter bei.
„Bevorzugt“ und „Ausgeschlossen“ zeigen alle gewählten Tags unabhängig von der Ansicht.
Der angemeldete Katalog hat weiterhin keine Tag-Zonen.

Produktlabels und gleichbedeutende OFF-Tags werden gemeinsam ausgewertet;
weitere OFF-Tags aus dem importierten Tag-Katalog und eigene persönliche Tags
(einschließlich Markenzuordnungen) bleiben eigenständig. Die Herkunft steht am Chip;
Open-Food-Facts-Daten sind mit einer kleinen „OFF“-Plakette markiert.
Eine redaktionelle Marke (`brand:<id>`) trifft Produkte mit dieser Marke oder
mit einer ihr zugeordneten OFF-Marke (ohne Doppelzählung; Quelle „Redaktion / OFF“,
sobald eine OFF-Marke zugeordnet ist). Nicht zugeordnete OFF-Marken
(`offbrand:<tag>`) werden ab
`produktkompass.off-labels.min-products` Produkten in der Standardliste angeboten.
Mit Suchbegriff durchsucht „Tags finden“ auch OFF-Marken und OFF-Labels unter
dieser Schwelle, mit und ohne JavaScript. Redaktionell ausgeblendete und technische
Labels bleiben dabei ausgeblendet. Redaktionelle
Unternehmen (`company:<id>`) schließen alle Ebenen ihrer Tochterunternehmen ein
und treffen Produkte, bei denen das Unternehmen am Produkt, das Unternehmen der
Marke oder das Unternehmen der Marke einer zugeordneten OFF-Marke dazugehört
(ODER-Verknüpfung). Weichen Produkt- und Marken-Unternehmen ab, treffen beide.
Die Chips nennen die Zahl der Tochterunternehmen und Marken, sofern vorhanden
(„inkl. 2 Tochterunternehmen und 3 Marken“).
OFF-`brand_owner` begründet keine Zugehörigkeit.
Fehlende Angaben sind unbekannt: Ein Ausschluss entfernt nur bekannte Treffer.
Ausgeschlossene Tags entfernen passende Produkte nur aus den Suchtreffern, niemals
aus der Einkaufsliste. Jeder erfüllte bevorzugte Tag zählt einmal für die Rangfolge;
danach entscheidet die Textrelevanz: exakter Produktname (App oder OFF), Name
beginnt mit dem Suchtext, Name enthält den Suchtext, Anzahl der Suchwörter im
Namen und anschließend in der Marke. Produktname und ID lösen Gleichstände stabil auf.
Mehrere Suchwörter müssen alle vorkommen, dürfen aber unterschiedliche Felder
treffen (z. B. „Bio Schokolade“: Bio-Tag und Produktname). Groß-/Kleinschreibung,
Reihenfolge der Wörter und zusätzliche Leerzeichen verhindern solche Treffer nicht.

„Tags finden …“ filtert ausschließlich die verfügbaren Tags der aktiven Ansicht
nach Namen, Herkunft und bekannten Aliasbegriffen, nicht nach Bedienelementen.
Ohne Eingabe werden bei mehr als 150 neutralen Tags die 150 häufigsten angezeigt;
in „Labels“ bleiben redaktionelle Standardoptionen und eigene Tags vorn.
Über „Tags finden …“ sind auch alle zunächst ausgeblendeten Tags erreichbar.
Zustände werden per −/+-Kapsel am rechten Chiprand oder Drag-and-drop geändert.
„−“ schließt aus, „+“ bevorzugt; erneutes Anklicken setzt den Zustand auf neutral.
Die Kapsel ist optisch klein, hat aber eine vergrößerte unsichtbare Klickfläche.
Ohne JavaScript bleibt eine Auswahlbox als Fallback verfügbar.
Zusätzlich zum Suchtext lässt sich eine Kategorie wählen; Suchtext und Kategorie
bleiben während der Sitzung erhalten. Der Textlink „Suche zurücksetzen“ leert beide.
„Alle Tags zurücksetzen“ lässt Suchtext, Kategorie, Einkaufsliste und Mengen unverändert.
Suchzustände stehen in der URL und werden zusätzlich dauerhaft pro Benutzer
gespeichert (Migration V22). Beim Öffnen ohne explizite Tag-Auswahl werden die
gespeicherten Präferenzen geladen, auch nach Abmeldung oder auf anderen Geräten.
Die Toggles und „Alle Tags zurücksetzen“ aktualisieren ebenfalls die gespeicherte Auswahl.
Produkte und Tag-Zuordnungen werden dabei nicht verändert. Schreibzugriffe sind
CSRF-geschützt; persönliche Tags werden auf Besitz geprüft. Verwaiste gespeicherte
Tags werden beim Laden ignoriert und beim nächsten Speichern entfernt. Unbekannte
Schlüssel in der URL liefern dagegen HTTP 400. Ohne JavaScript speichert „Suchen“ die
Auswahl ebenfalls; Suchtext und Kategorie bleiben bei Anwendung und Zurücksetzen erhalten.
Unter „Mein Konto“ `/account` (Abschnitt „Sucheinstellungen“) sind die gespeicherten
bevorzugten und ausgeschlossenen Tags sichtbar und lassen sich per CSRF-geschütztem
POST komplett zurücksetzen; danach geht es fest zurück zu `/account`.
Die Produktsuche startet über „Suchen“ (auch per Enter),
nicht automatisch beim Tippen oder Ändern der Tags. Jeder Suchaufruf verwendet
den aktuellen Text und die ausgewählten Tags, auch bei unveränderter Eingabe.
Tag-Änderungen werden unabhängig davon automatisch gespeichert und bleiben
beim Navigieren zu Details, Katalog und zurück zur Einkaufsliste erhalten.
Interne Links warten nötigenfalls auf noch laufende Speichervorgänge.
Der zuletzt ausgeführte Suchtext bleibt in der Anmeldungssitzung erhalten;
noch nicht abgesendete Eingaben werden zusätzlich je Benutzer im Browser-Tab
zwischengespeichert. Bei null Treffern bleibt die Ergebnisfläche ausgeblendet.
Bevorzugte und ausgeschlossene Zonen sind durch Rahmen, Hintergrund, Symbole
und Erklärungstexte hervorgehoben.
Der gemeinsame Such-Tag „Milch (einschließlich Spuren)“ wertet bekannte
Milch-Labelvarianten sowie explizite Milch-Einträge in OFF-Allergen- und
Spurenfeldern aus. Bestehende Auswahlen wie „contains milk“ oder „enthält Milch“
werden diesem Tag zugeordnet und zählen nur einmal. Laktosefreiheit wird nicht
mit Milchfreiheit gleichgesetzt; fehlende Angaben bleiben unbekannt.
Die Such-Tags „Nutri-Score A“ bis „Nutri-Score E“ berücksichtigen sowohl den
App-Score als auch den OFF-Score und entsprechende Verpackungstags. Bei
widersprüchlichen Angaben genügt jeder passende Wert für einen Ausschluss.
Diese fachlichen Zuordnungen gelten gleichermaßen für Ausschluss und Boost;
persönliche Tags bleiben unabhängig davon.
Die Suche lädt ausschließlich das HTML-Trefferfragment über `/cart/results`.
Dabei wird nicht die ganze Seite gerendert oder der gesamte
OFF-Tag-Katalog geladen; ausgewählte Tags werden weiterhin serverseitig validiert.

## Händlerkataloge und Händlerlisten

In der Einkaufsliste kann eine neue Händlerliste aus einem gespeicherten
Katalog erstellt werden. Ein Admin importiert dazu über `/admin/retailer-catalog`
eine UTF-8-CSV mit Semikolon-Trennung. Die herunterladbare Vorlage zeigt die
unterstützten Spalten: Produktname (Pflicht), externe ID, Marke, Kategoriepfad,
Packungsgröße, Preis, Produkt-/Bild-URL, Beschreibung, Vorlieben, Allergene,
Spuren und Verfügbarkeit. URLs müssen HTTP(S) sein. Je Händlercode wird der
Snapshot vollständig ersetzt; fehlerhafte Importe überschreiben den bisherigen
Bestand nicht. Der Import ruft keine Händlerseite oder URL ab.

Für jedes Produkt in der Einkaufsliste muss der Nutzer einen vorgeschlagenen Katalogtreffer
bestätigen oder den Originalnamen als manuell zu prüfende Position übernehmen.
Vorschläge verwenden Namen, Kategorien und explizit vorhandene Vorlieben; sie
bestätigen weder das Sortiment einer bestimmten Filiale noch aktuelle Verfügbarkeit.
Zusätzlich werden die bekannten Katalog- und OFF-Labels des jeweiligen
Produkts aus der Einkaufsliste mit den importierten Händler-Tags verglichen. Nach den explizit
bevorzugten Tags werden Kandidaten mit mehr passenden Ausgangslabels höher
sortiert, danach entscheidet die Text-/Kategorieähnlichkeit. Explizite Ausschlüsse
gelten unverändert. Gleichwertige Katalog-/OFF-Labels zählen nicht doppelt.
Die Vorschau zeigt passende und nicht bestätigte Ausgangslabels mit ihrer Herkunft.
Fehlende Händlerangaben bleiben unbestätigt; Labels werden weder kopiert noch
aus Zutatenlücken abgeleitet. Kandidaten ohne Labeltreffer bleiben auswählbar.
Bestätigte Treffer werden nutzerbezogen für spätere Vorschauen vorgemerkt. Die
gespeicherte Liste behält Namen, Mengen und Preise als Snapshot und kann als
Semikolon-CSV exportiert werden. Tabellenkalkulations-Formelpräfixe in Textfeldern
werden beim Export entschärft. Der Dateiname lautet `haendlerliste-<id>.csv`;
Export-URL und CSV-Spalten bleiben unverändert. Alle gespeicherten Listen stehen
unter „Mein Konto“ `/account` im Abschnitt „Meine Händlerlisten“ mit Detail- und CSV-Link; die Einkaufsliste
verlinkt dorthin.

Der vorinstallierte `DEMO`-Katalog enthält ausschließlich synthetische Beispiele
und kann nicht durch einen Upload überschrieben werden. Keine Lidl-Daten und kein
Crawler oder automatischer Abruf sind Bestandteil des öffentlichen Projekts.
Echte lokale Importdaten müssen unabhängig von der technischen Importfunktion
rechtmäßig erhoben und genutzt werden. Fehlende Zutaten-, Allergen- und
Spurenangaben bleiben unbekannt und werden nicht als „frei davon“ interpretiert.

## Rezeptideen aus der Einkaufsliste mit Mealie

In der nicht leeren Einkaufsliste führt „Rezeptideen (Mealie)“ zu `/cart/recipes`.
Der Link erscheint nur, wenn Base-URL und API-Token nicht leer sind.
Die optionale Anbindung sucht **bestehende Rezepte in einer eigenen lokalen
Mealie-Instanz**, sie generiert keine Rezepte und nutzt keinen öffentlichen
Rezeptkatalog. Jedes Produkt aus der Einkaufsliste muss bewusst einer strukturierten
Mealie-Zutat zugeordnet oder übersprungen werden. Es gibt keine automatische
Gleichsetzung von Produktname und Zutat.

Erst beim Absenden gehen die ausgewählten Zutaten-UUIDs an Mealie.
Benutzername, Produktnamen, Mengen und persönliche Vorlieben werden nicht
übermittelt; die Einkaufsliste bleibt unverändert. Gleiche Zutaten werden für die
Rezeptsuche zusammengefasst. Die Vorschau zeigt Rezeptnamen und fehlende Zutaten.
„Keine fehlende strukturierte Zutat“ ist **keine Aussage über ausreichende
Mengen, Vorräte, Allergene oder unstrukturierte Rezeptangaben**.
Vorlieben/Ausschlüsse werden nicht auf Rezepte übertragen. Geräte und
Zubereitung sind direkt in Mealie zu prüfen.

### Lokale Einrichtung

Mealie ist im Compose-Profil `recipes` enthalten, getrennt von der
ProduktKompass-Datenbank und nur auf `127.0.0.1:9925` veröffentlicht.
Zum Starten ausschließlich dieses optionalen Dienstes:

```powershell
docker compose --profile recipes up -d mealie
```

Unter `http://localhost:9925` die Mealie-Ersteinrichtung durchführen,
das anfängliche Passwort ändern und im eigenen Benutzerprofil einen API-Token
erstellen. Rezepte und strukturierte Zutaten müssen dort angelegt werden.
Der Token bestimmt den zugänglichen Mealie-Rezeptbestand; bei mehreren
ProduktKompass-Nutzern wird dieselbe konfigurierte Mealie-Instanz verwendet.
Tokens gehören nicht in Git, Rezeptdateien oder Logs.

ProduktKompass anschließend **lokal auf dem Host** mit diesen
Umgebungsvariablen starten (Token durch deinen eigenen ersetzen):

```powershell
$env:MEALIE_BASE_URL = "http://localhost:9925"
$env:MEALIE_API_TOKEN = "<eigener Mealie-API-Token>"
.\mvnw.cmd spring-boot:run
```

Auch für den IDE-Start lassen sich diese Variablen in der Run-Konfiguration
setzen. Diese erste Integration akzeptiert ausschließlich HTTP auf
`localhost`, `127.0.0.1` oder `::1`; entfernte Server und Weiterleitungen
werden abgewiesen. Der ProduktKompass-App-Container kann mit dieser
Loopback-Adresse nicht auf den separaten Mealie-Container zugreifen.
Eine netzwerkfähige oder nutzerindividuelle Anbindung ist nicht enthalten.
Ohne Base-URL oder Token bleibt der Einkaufslisten-Link ausgeblendet; beim direkten
Aufruf von `/cart/recipes` erscheint ein Einrichtungshinweis. Verbindungs-, Authentifizierungs-
und ungültige API-Antworten werden als Fehler gezeigt, nicht als leere Treffer.

### Kleine Demo ohne fremde Rezeptdaten

Lege beispielsweise diese selbst erstellten Testrezepte in Mealie an, mit
**strukturierten Food-Zuordnungen** statt ausschließlich Freitext-Zutaten:

| Testrezept | Strukturierte Zutaten |
| --- | --- |
| Demo-Tomatenreis | Reis, Tomaten, Olivenöl |
| Demo-Kichererbsenpfanne | Kichererbsen, Tomaten, Olivenöl |
| Demo-Haferbrei | Haferflocken, Haferdrink |

Fülle die ProduktKompass-Einkaufsliste etwa mit Reis und Tomaten, ordne die beiden
Mealie-Zutaten zu und starte die Suche. Olivenöl sollte beim entsprechenden
Testrezept als fehlende Zutat erscheinen. Ein Nonfood-Artikel kann bewusst
übersprungen werden. Mengenumrechnung und Ernährungs-/Allergenprüfung sind
ausdrücklich nicht Bestandteil dieses Demonstrationsablaufs.

### API-Vertrag und Abgrenzung

Compose pinnt Mealie auf `v3.29.0`. Die Anbindung nutzt
`GET /api/foods` mit Pagination (maximal 5.000 Zutaten) und
`GET /api/recipes/suggestions` mit wiederholten `foods=<UUID>`-Parametern,
`limit=10` und `maxMissingFoods=5`. Mealie-Vorratsdaten, Geräte-Vorräte und
automatische Zutatenersetzungen sind für diese Anfrage deaktiviert.
GET/Pagination und das Antwortfeld `missingFoods` wurden mit den offiziellen
[Vorschlagsschemas](https://github.com/mealie-recipes/mealie/blob/v3.29.0/mealie/schema/recipe/recipe_suggestion.py)
und [Zutatenschemas](https://github.com/mealie-recipes/mealie/blob/v3.29.0/mealie/schema/recipe/recipe_ingredient.py)
abgeglichen. Mealie ist ein separat betriebenes Drittprogramm mit eigener
Lizenz; die Rezeptinhalte brauchen ebenfalls eine geeignete Nutzungsgrundlage.
Die [Installationsdokumentation](https://mealie.io/documentation/getting-started/installation/sqlite/)
beschreibt dessen Betrieb.
