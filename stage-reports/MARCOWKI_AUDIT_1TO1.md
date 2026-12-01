# Audyt wyglądu „Dom w marcówkach” względem strony ARCHON (2026-12-01)

Polecenie OWNER-a: zrobić audyt wyglądu domu w Marcówkach, bo model nie jest 1:1 z tym, co widać na stronie, i
przygotować poprawki, żeby model nie miał skaz.

**Status: AUDYT + POPRAWKI (2026-12-01, „napraw”).** Wynik w sekcji „Poprawki” na końcu. Niżej są wykryte różnice, ich przyczyny i ścieżki naprawy zgodne z regułami repo
(bez wyjątków pod konkretny dom; poprawka przez ogólną regułę analizatora/kompilatora albo przez jawną decyzję
OWNER-a związaną ze źródłem).

## Źródło i metoda

- Strona: `https://www.archon.pl/projekty-domow/projekt-dom-w-marcowkach-ge-m2fa281446a8ca`, odczyt 2026-12-01
  05:11 UTC (HTTP 200). Obrazy pobrane do katalogu roboczego poza repozytorium (nie commitowane): widok-1 (front,
  wizualizacja), widok-2 (ogród, wizualizacja), elewacja frontowa, ogrodowa, dwie boczne, przekrój, rzuty parteru
  i poddasza.
- Model: scena aplikacji `marcowki-c-v35414` (owner-v35414, model `a66428c8…59a0f5`, plik sceny `680a3f4b…d47166`).
- Rendery modelu: rasteryzator dowodowy (`PresentationRaster`, bez cieni, AO i odbić) w widokach front, ogród,
  lewy, prawy (rzut równoległy) i dwie perspektywy na wysokości oczu (front 18°, ogród 180°), w wyglądach Model
  i Realistyczny. Rendery poza repozytorium.
- Rozstrzygnięcia: rzut i przekrój przebijają elewację, elewacja przebija wizualizację. Wizualizacja potwierdza
  tylko obecność cechy i jej charakter (np. kolor/materiał), nie wymiar.
- Każde podejrzenie sprawdzone w danych sceny (granice obiektów, materiały), nie tylko na obrazie.

## Co jest zgodne (nie ruszać)

| Cecha | Źródło | Model |
|---|---|---|
| Bryła główna z dachem dwuspadowym | kalenica +7,95, dach 40° (przekrój) | kalenica 7,95 |
| Biała gruba rama szczytu, cofnięta ściana szczytowa (podcień 1,0 m) przód i tył | rzut: 100 przód i tył | ściany szczytowe na z≈1,1 m i ≈13,5 m, rama ~0,67 m szer. |
| Ciemny blok garażu z płaskim dachem, wysunięty z daszkiem nad wejściem | rzut: 415 szer., 100 podcienia | `roof-attached-0` do z=0, brama na z≈1,1 m — **podcień jest** (na renderze bez cieni wyglądał płasko; to nie błąd) |
| Drewniane okładziny: front w szczycie i z lewej na parterze; tył po bokach dużego okna | elewacje | są, w tych samych polach |
| Trójkątne okno frontu nad balkonem, szklana balustrada na dachu bloku | widok-1, elewacja frontowa | `opening-1-front-4-0`, `railing-front-1` |
| Tył: dwa okna w ciemnym szczycie, szklany balkon na ciemnym pasie, duże przesuwne okno na parterze | widok-2, elewacja ogrodowa | `opening-1-rear-6-0/1`, `balcony-rear-1`, `opening-0-rear-2-0` |
| Boki: lewy — wąskie okno i ciemny panel z oknem; prawy — blok garażu z uskokiem, duże okno; 2 + 1 okna połaciowe | elewacje boczne | zgodne położenia |
| Dwa kominy na prawej połaci | elewacja prawa | `chimney-0`, `chimney-1` |

## Różnice (skazy)

Priorytet: P1 — widać od razu i zmienia charakter domu; P2 — widać przy oglądaniu; P3 — detal.

| # | P | Co | Źródło | Model | Przyczyna (pierwsza zła decyzja) | Ścieżka naprawy |
|---|---|---|---|---|---|---|
| A1 | P1 | **Biała rama szczytu wystaje ponad dach** zamiast być przykryta pokryciem z cienką ciemną obróbką | elewacje boczne: dach ciemny na całej długości, bez białych pasów na końcach; widok-1/2: cienka ciemna krawędź na górze ramy | na elewacjach bocznych białe pasy ~1 m na obu końcach od okapu do kalenicy; z frontu brak ciemnej krawędzi | kompilator/system dachu: połacie kończą się na wewnętrznym licu ramy; rama nie dostaje pokrycia ani obróbki | ogólna reguła kompilatora: rama szczytowa leżąca w obwiedni dachu ma górę pod pokryciem (połać przedłużona do zewnętrznego lica ramy) i ciemną obróbkę krawędzi jako osobny element; regresja na drugim domu z ramą (ADR v3.54.21 system dachu) |
| C1 | P1 | **Drzwi wejściowe przeszklone** | widok-1, elewacja frontowa: drzwi ciemne (antracyt), pełne, z wąskim pionowym przeszkleniem | `opening-0-front-0-1-leaf`: materiał Glazing (całe skrzydło szkło) | odczyt wypełnienia drzwi: brak klasy „pełne z doświetlem” | korekta otworu (`UPDATE_OPENING`, wypełnienie) przez wykonawcę korekt z bramką źródła na elewacji frontowej; ogólnie: klasa wypełnienia drzwi pełne/przeszklone z kontrastu wnętrza ramki |
| D1 | P2 | **Drzwi z garażu do ogrodu drewniane** | elewacja ogrodowa: przeszklone drzwi 0,9 × 2,1 m w ciemnej ramie; rzut: drzwi 100/210 | `opening-0-rear-10-0-leaf`: Timber cladding | jak C1 (odwrotny przypadek) | jak C1 |
| E1 | P2 | **Kolor dachu ciepły szarobrązowy** | elewacje boczne i wizualizacje: antracytowa dachówka | `mat-roof` `#5a5550` | wartość domyślna rekonstrukcji (`pal.roof ?? '#5a5550'`): paleta nie została odczytana | ogólna reguła: barwa pokrycia mierzona z połaci na elewacjach bocznych (`SOURCE_DERIVED`, z pikseli w masce połaci) zamiast domyślnej; bez wartości — domyślna z jawnym `DISPLAY_ASSUMPTION` |
| E2 | P2 | **Drewno za ciemne i za pomarańczowe, bez pionowych listew** | jasny modrzew w pionowych listwach | `mat-timber` `#b07a4a`, gładka płaszczyzna | jak E1 (`pal.accent ?? '#b07a4a'`) | barwa jak E1; listwy jako prezentacja (jak dachówki: generator na płaszczyźnie powierzchni drewna, bez elementów i id, jedna encja) |
| E3 | P3 | Kominy jasnoszare | ciemne (antracyt) | `mat-chimney` `#6d6a66` | jak E1 | jak E1 |
| E4 | P3 | Taras od ogrodu jako szara kostka | drewniany pomost | `terrace-rear-66`: Terrace paving | klasyfikacja nawierzchni tarasu | `SET_FINISH` ze świadkiem (widok-2 tylko jako potwierdzenie charakteru) |
| F1 | P3 | Okna w szczycie od ogrodu jako trójkąty wchodzące w narożnik ramy | pięciokąty: pionowy brzeg zewnętrzny, góra po skosie, szprosy | dwa okna do lica ramy | do potwierdzenia na elewacji ogrodowej w pełnej rozdzielczości | po potwierdzeniu: `UPDATE_OPENING` (kształt) |
| V1 | P2 | **Wygląd „Realistyczny” nie czyta wykończeń modelu**: blok garażu jasnoszary zamiast ciemnego, rama i szczyt tył mają barwy grup | blok garażu, szczyt od ogrodu i pas balkonu ciemne | paleta po grupach semantycznych, niezależna od materiałów | decyzja z APK 1360: wygląd ogólny, „ten sam na każdym domu” | przeglądarka: Realistyczny bierze barwę z materiału modelu (to dane ze źródła), a realizm daje światło i parametry powierzchni wg klasy materiału; grupa tylko jako zapas |

Uwaga do A1/E1–E3: to nie są wyjątki pod Marcówki. Domyślne barwy i brak pokrycia na ramie dotyczą każdego domu z
taką cechą; poprawka ma przejść regresję na drugim domu (Bakopy/Ballina) bez pogorszenia.

## Kolejność poprawek (propozycja)

1. **V1 — przeglądarka** (mały zakres, bez zmiany modelu): Realistyczny z barwami materiałów modelu.
2. **A1 — rama pod pokryciem** (kompilator, ogólna reguła, nowa scena z tego samego modelu właściciela).
3. **E1–E3 — barwy z elewacji** (ogólny odczyt palety, `SOURCE_DERIVED`), plus listwy drewna jako prezentacja.
4. **C1, D1, E4, F1 — korekty otworów i nawierzchni** przez wykonawcę korekt z bramką źródła; nowy model
   właściciela (owner-v3.54.22) z rodowodem każdej decyzji.
5. Nowe APK, porównanie tych samych sześciu widoków przed/po, kontrola na telefonie.

## Ograniczenia audytu

- Rendery modelu bez cieni i odbić; telefon pokaże więcej (np. głębię podcienia).
- Wizualizacje ARCHON są oświetleniem nocnym/dziennym i mają znak wodny; użyte tylko do charakteru cech.
- F1 wymaga sprawdzenia na większym obrazie elewacji; do tego czasu `TRACE_UNCERTAIN`.
- Android UI NOT_VERIFIED (brak urządzenia w tej sesji).

## Poprawki (2026-12-01, polecenie „napraw”)

Decyzja architektoniczna: `docs/ADR-V35422-VERGE-CAP-AND-OWNER-AUDIT.md`. Nowa scena startowa `marcowki-c-v35422`
(model owner-v35422, `230f8560…6c97`; plik sceny `b7d06b1d…b35e`, contentHash `2761c90f…d64e`); v35414 zostaje
w galerii, zamrożony.

| # | Status | Jak |
|---|---|---|
| A1 | NAPRAWIONE | schemat: opcjonalna czapa deski szczytowej; kompilator: czapa jako pokrycie (część ROOF, materiał dachu), deska niżej o jej grubość; rekonstrukcja: każda odczytana rama dostaje czapę 0,05 m; Marcówki: czapa jako decyzja właściciela ze źródłem (elewacje boczne). Bok: dach ciemny do końców; front: cienka ciemna krawędź na ramie |
| C1 | NAPRAWIONE | drzwi wejściowe: pełne skrzydło antracytowe + stałe doświetlenie (0,7/0,3, `VISUAL_INFERRED`), źródło: elewacja frontowa x 268–295, widok-1 |
| D1 | NAPRAWIONE | drzwi garaż → ogród: przeszklone w antracytowej ramie (`SOURCE_DERIVED`, elewacja ogrodowa x 143–166) |
| E1 | NAPRAWIONE (decyzja) | dach `#5a6069` = średnia z elewacji bocznych (było domyślne `#5a5550`) |
| E2 | CZĘŚCIOWO | drewno `#ad8d70` = średnia z frontu i tyłu (było `#b07a4a`); pionowe listwy — NIE (następny krok) |
| E3 | NAPRAWIONE (decyzja) | kominy `#666b70` z elewacji (było `#6d6a66`) |
| E4 | NAPRAWIONE | taras od ogrodu: pomost drewniany (`DECK`, `VISUAL_INFERRED`, widok-2) |
| F1 | NIE | niepewne (`TRACE_UNCERTAIN`) — wymaga większej elewacji |
| V1 | NAPRAWIONE | Realistyczny: barwy materiałów modelu; ościeżnice drzwi antracytowe; dachówki z barwy dachu |

Barwy E1–E3 są decyzjami dla Marcówek (pomiar w nazwanych ramkach pikseli), nie regułą analizatora; ogólny odczyt
palety z elewacji jest następnym krokiem. Testy: geometria/model 186, rekonstrukcja 1688, pakiety zależne 1063, sceny
142 (w tym `owner-v35422.test.ts`: geometria i id v35414 bajt w bajt, zmienione tylko pozycje audytu), Android 521.
Android UI NOT_VERIFIED (brak urządzenia): do sprawdzenia na telefonie dach na ramach z boku, drzwi, kolory w świetle Filamenta.
