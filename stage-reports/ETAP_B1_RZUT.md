# Etap B1 • rzut bez odmowy: przybliżenie zamiast stopu

16 grudnia 2026 · gałąź `b1-plan-approximate` od `main` e84ced5a · ścieżka lokalna (telefon), bez API i płatnych wywołań.

Polecenie OWNER-a: nie potrzeba wymiarów co do centymetra; dom ma dać się rozpoznać. Wartość przybliżona jest dozwolona,
ale musi być **nazwana przybliżoną**, a nie udawać zmierzonej. Ten etap dotyczy strony rzutu: skali, ścian, kondygnacji,
drzwi wewnętrznych i wysokości pod dach. Elewacje, otwory zewnętrzne, dachy i lukarny robi równolegle etap B2.

## W skrócie

- **Żaden z 21 domów (9 deweloperskich, 6 „do obejrzenia”, 6 kontrolnych z A1) nie kończy się już odmową na rzucie.**
  Przed zmianą odmawiało 6: bursztynkach, diaskiach, głóg, agrest, perłówka, aromy. Każdy z nich dostaje teraz model
  oznaczony `APPROXIMATE_PLAN` z podstawą (z czego wzięto skalę i obrys) i z powodem w wyniku.
- **9 domów deweloperskich: ta sama geometria** (powierzchnia, kondygnacje, dachy, otwory, ściany, pokoje, kominy, okna
  dachowe bez zmian). Zmienił się tylko skrót modelu, bo drzwi wewnętrzne dostały `usage: INTERIOR` i parę pomieszczeń
  w opisie dowodu.
- **Dziewannie (piwnica):** parter stoi na ±0,00, piwnica na −2,51, poddasze na +2,80. Wcześniej parter był na −2,51
  i miał 11 m wysokości, a piwnica na −5,31.
- **Poddasze, którego rzutu nie dało się położyć na parterze, nie znika.** Dotyczy dziewanny, bursztynek, piórkówek
  i agrestu: każdy ma teraz 2 kondygnacje nad ziemią zamiast jednej, rozciągniętej pod dach.
- **Liczba ze strony nie jest już sędzią odczytów ratunkowych.** Progi ±8 % i ±6 % w `fragmented-walls.ts` usunięte.
  Odczyt przyjmują bramki samego rysunku, a zgodność z katalogiem jest raportowana. Gdy liczba ze strony ustawiła skalę
  albo wybrała odczyt, wynik **nie** podaje jej jako potwierdzenia (`coverage: NOT_ASSESSED` z kodem przyczyny).

## Co zmieniono

1. **Przybliżony rzut zamiast odmowy** (`reconstruction/src/v2/approximate-plan.ts`, nowy). Moduł działa tylko po stopie
   ścisłego odczytu rzutu: kody `PLAN_NO_*`, `PLAN_LAYOUT_REJECTED`, `PLAN_RESOLUTION_INCONCLUSIVE`,
   `METRIC_RESOLUTION_INCONCLUSIVE`, `BOUNDARY_RESOLUTION_INCONCLUSIVE`. Brak rzutu albo rzut nieczytelny dalej kończą się
   odmową. Odczyty są sprawdzane w kolejności, najpierw te z samego rysunku, potem liczby ze strony, na końcu goły obrys:
   - `FIRST_READING`: pierwszy odczyt, odrzucony tylko przez powierzchnię z katalogu;
   - `BEST_DRAWING_READING`: najlepszy odczyt z rozwiązywacza rzutu. Rozwiązywacz zwraca go teraz w wyniku
     INCONCLUSIVE, ale sam go nie przyjmuje;
   - `SHEET_WINDOW`: ściany czytane przez okno grubości z rozkładu pasm danego arkusza (pkt 3);
   - `PIER_READING`: czarne filary łączone przez szerokie przeszklenia, w skali rejestracji;
   - `DRAWING_SCALE`: skala, którą podają niezależne odczyty wymiarów (najwięcej świadków), najwyżej 3;
   - `PUBLISHED_EXTENT` / `PUBLISHED_FOOTPRINT`: skala ze strony nałożona na odrysowany obrys, opisana jako
     „scale from the page figure (approximate)”;
   - `OUTLINE_WALLS`: sylwetka budynku z domkniętego tuszu, ściany parametryczne o założonej grubości 0,40 m
     (`DISPLAY_ASSUMPTION`). Gdy rzut nie ma skali, skala wynika z narysowanej ściany przyjętej jako ta ściana.

   Odczyt musi być budynkiem: mieć bryłę, ramę świata, ściany 15–70 cm i nie dostać odmowy bramki za nakładanie się brył
   czy brak kondygnacji. Powierzchnia z katalogu nie odrzuca przybliżenia. Bramka zgłasza wtedy `FOOTPRINT_AREA_MISMATCH`
   jako DEGRADING, nie BLOCKING (`layout-gate.ts`, opcja `footprintReportOnly`). Odczyt dalszy od katalogu niż 20 %
   (własny próg bramki, nie nowy) czeka, aż sprawdzone zostaną pozostałe, i jest użyty, gdy żaden inny nie stoi.
   W `planDiagnostics.approximate` i w śladzie (`APPROXIMATE_PLAN`) zapisane są: podstawa, źródło skali
   (`DRAWING_READINGS` / `REGISTRATION_UNCONFIRMED` / `PAGE_FIGURE`), kod ścisłego stopu, wszystkie sprawdzone odczyty
   z wynikiem oraz to, czy katalog jest niezależnym sprawdzeniem (`consistencyIndependent`, `figureChoseReading`).
   Wynik dostaje lukę AMBIGUOUS „the plan reading and its scale (approximate)”. Opcja `approximatePlan: 'OFF'`
   w `reconstructV2` i `runAnalysis` przywraca ścisłą odmowę.
2. **Odczyty ratunkowe z 14.12** (`fragmented-walls.ts`, A1 poz. 1). `recoverFragmentedPlan` nie wymaga już ±8 %
   do katalogu: rozstrzyga pokrycie ścian ≥ 0,75, bryła, rama i bramka. Katalog nadal pyta (parter < 80 % katalogu),
   ale udział jest tylko raportowany. Nowy wyzwalacz `WALLS_UNEXPLAINED` działa na stronach bez powierzchni zabudowy:
   pyta sam rysunek, gdy bryły pierwszego odczytu tłumaczą mniej niż 3/4 ciemnych ścian. `recoverAmbiguousStorey` nie
   wymaga już ±6 % ani bycia bliżej katalogu niż przedtem. Pomiar (`measurement.ts` 1.1.0) mówi `PLAN_APPROXIMATE`, a gdy
   katalog ustawił skalę albo wybrał odczyt, podaje `COVERAGE_IS_SCALE_SOURCE` / `COVERAGE_CHOSE_READING` zamiast
   `MATCHES`. Przykład: piórkówki miały „MATCHES 0,0 %” z konstrukcji, teraz mają `NOT_ASSESSED` z przyczyną.
3. **Okno grubości ścian** (A1 poz. 2 i 4). `sheetWallWindow` w `layout.ts` wyznacza okno z rozkładu grubości pasm
   arkusza: kwantyle 5 % i 95 % długości pasm o długości co najmniej 3 ścian, ±10 %. **Nie zastąpiło stałych 0,45/1,9**,
   bo zmiana psuła domy deweloperskie. W powtórce na 21 domach z oknem z arkusza:
   - Jabłonki: 104,5 → 94,0 m²;
   - Bakopy: tracą dach złożony;
   - aromy: 143,7 → 120,9 m²;
   - diaski: 142,8 → 180,3 m² wobec 177,8 m² w katalogu (poprawa);
   - bursztynki: dostają poddasze (poprawa).

   Zgodnie z regułą („poprawa jednego domu kosztem drugiego jest odrzucana”) okno z arkusza działa tylko w ścieżce
   przybliżonej (`SHEET_WINDOW`), gdzie stałe okno już zawiodło. `MIN_MASS_WALL_FRACTION` bez zmian.
4. **Piwnica i łańcuch kondygnacji** (`solve.ts` `levelsFrom`, `structural.ts`):
   - ±0,00 jest wstawiane także między znakiem piwnicy a znakiem nad terenem. Wcześniej działo się to tylko wtedy,
     gdy najniższy znak był dodatni.
   - Znak okapu musi leżeć powyżej ±0,00.
   - Kondygnację nad terenem, którą pokazuje rzut, ale której rzutu nie dało się położyć (`AMBIGUOUS` /
     `NOT_REGISTERED`), przejmuje najwyższa bryła. Dostaje lukę „APPROXIMATE”, tak jak kondygnacja znana tylko
     z przekroju. Opcja `approximateStoreys`.
5. **Koszt OCR.** Profil procesora pełnego biegu (robinie, 232 s) pokazał, że główny wątek spędza 87 s w czytniku
   wywołań otworów (`callouts.ts`, renderowanie wzorców cyfr). Około 80 s to czekanie na wątek OCR, a odczyt liczb
   i kraty to tylko kilka sekund. Zmiana: jeden ograniczony bajtami bufor renderów na cały bieg zamiast nowego na każdy
   arkusz (`extract.ts` → `renderCache`). Render jest czystą funkcją klucza, więc odczyty są te same. Sprawdzono to na
   6 pełnych biegach: `metrics.json` jest identyczny bajt w bajt z biegiem bazowym. W izolowanym pomiarze czytnik wywołań
   na 8 arkuszach robinii zszedł ze 104 s do 85 s (−18 %). Wczesnego badania wykonalności skali przed OCR **nie zrobiono**.
   Po pkt 1 bieg prawie nie kończy się już porażką na rzucie, więc „droga porażka” w dużej mierze zniknęła. Czas udanego
   biegu wymaga przebudowy kolejności (czytnik wywołań w czasie czekania na OCR). Jest to opisane niżej jako otwarte.
6. **Drzwi wewnętrzne** (`emit.ts`). Każda przerwa w ściance działowej, którą czytnik wnętrza uznał za drzwi, staje się
   otworem i modułem `INTERIOR_DOOR` w tym miejscu, z `usage: 'INTERIOR'`. W dowodzie zapisana jest para pomieszczeń
   („between Łazienka (…) and …”). Schematu modelu nie zmieniono. Pomieszczeń bez żadnych drzwi (próg 0,35 m od krawędzi)
   jest teraz 0–2 na dom, głównie schowki i szachty poniżej 3 m². Wyjątek to rukole: 5 takich pomieszczeń, w tym 7,0 m²
   i 5,7 m². Bez wykrytej przerwy drzwi nie są dopisywane, bo OWNER chce miejsc z rzutu, a nie zgadywanych.
7. **Dach bez wysokości budynku** (`roof-datum.ts`, A1 poz. 7). Brak `building_height` albo brak ścianki kolankowej
   nie usuwa już kalenicy. Gdy nie ma wydrukowanej ścianki kolankowej, rozważane są kolejno:
   - okap z przekroju (`SECTION_EAVES`);
   - ściany pełnej górnej kondygnacji (`TOP_STOREY_WALLS`);
   - założona ścianka kolankowa poddasza 1,0 m (`ASSUMED_KNEE_WALL`, `DISPLAY_ASSUMPTION`).

   Bez wysokości budynku poziom jest „unchecked” i mówi to ostrzeżenie `APPROXIMATE_ROOF_DATUM`. Kształt dachu należy
   do B2.

Wersje: `SOLVER_V2_VERSION` 2.45.0 → **2.46.0** (opis w `reconstruct-v2.ts`), `ANALYSIS_SERVICE_VERSION` 1.11.0 → 1.12.0,
`MEASUREMENT_SCHEMA_VERSION` 1.0.0 → 1.1.0, nowy `APPROXIMATE_PLAN_VERSION` 1.0.0. **Uwaga:** B2 również podniósł solver
do 2.46.0. Ten konflikt rozstrzyga scalenie: obie gałęzie zmieniają wynik, więc po scaleniu potrzebna jest wersja 2.47.0
z obydwoma opisami.

## Przed i po (powtórka na tych samych odczytach wymiarów, `reuseMetrics`)

„Pow.” to płyta kondygnacji na ±0 (lub najniższej) wobec katalogu. Kondygnacje to rzędne poziomów modelu. „Op.” to
otwory, „dw” to moduły `INTERIOR_DOOR`. Przed: kod e84ced5a, czyli zrzuty A1 (dom deweloperski i kontrolny) i B1
(domy do obejrzenia). Po: HEAD tej gałęzi.

| dom | zbiór | przed | po | podstawa po |
|---|---|---|---|---|
| marcowki | dev | 130,7/131,16 · 0; 3,06 · F+G · op 22 · dw 10 | bez zmian (skrót: drzwi) | ścisła |
| bakopy | dev | 226,5/227,89 · 0 · 5 połaci · op 29 | bez zmian | ścisła |
| lucernie | dev | 95,2/97,92 · 2 kond. · G · op 17 | bez zmian | odczyt filarów (bez ±8 %) |
| rukoli | dev | 108,4/114,51 · 2 kond. · F2+4 poł. | bez zmian | odczyt filarów (bez ±8 %) |
| werbenach | dev | 115,3/115,08 · 2 kond. | bez zmian | ścisła |
| jablonkach | dev | 104,5/104,81 · 2 kond. · G | bez zmian | piętro z filarów (bez ±6 %) |
| klematisach | dev | 79,0/90,52 · 2 kond. · **bez dachu** | bez zmian, nadal bez dachu | ścisła |
| narcyzach | dev | 85,3/91,68 · 2 kond. · G | bez zmian | ścisła |
| zefirantach | dev | 129,7/138,25 · 2 kond. · 4 poł. | bez zmian | ścisła |
| robiniach | do obejrzenia | 88,3/86,65 · 0; 2,88 | bez zmian | odczyt filarów |
| dziewannie | do obejrzenia | 104,1/126,84 · **−5,31; −2,51** (parter 11 m) · dw 12 · kominy 2 | 104,1 · **−2,51; 0,00; 2,80** · dw 15 · kominy **0** | ścisła + poddasze przybliżone |
| bursztynkach | do obejrzenia | **ODMOWA** PLAN_NO_BUILT_REGIONS | 147,2/150,47 · 0; 2,46 · G · op 30 · dw 14 · kominy 2 · okna dach. 7 | PIER_READING |
| diaskiach | do obejrzenia | **ODMOWA** METRIC_RESOLUTION_INCONCLUSIVE | 142,8/177,8 (80 %) · 0; 3,08 · F · op 29 · dw 10 | PIER_READING (skala niepotwierdzona) |
| kalateach | do obejrzenia | 138,8/165,14 · 2 kond. | bez zmian | ścisła |
| jalowcach | do obejrzenia | 202,1/202,19 · 1 kond. | bez zmian | ścisła |
| c-glogu | kontrolny A1 | **ODMOWA** METRIC | 113,0/133,74 (84 %) · 2 kond. · F+4 poł. · dw 10 | SHEET_WINDOW |
| c-agrescie | kontrolny A1 | **ODMOWA** METRIC | 86,6/86,78 · 0; 3,06 · G · dw 6 | BEST_DRAWING_READING (katalog wybrał) |
| c-perlowce | kontrolny A1 | **ODMOWA** METRIC | 80,4/87,34 · 2 kond. · G · kominy 3 | PIER_READING (katalog wybrał) |
| c-aromach | kontrolny A1 | **ODMOWA** PLAN_RESOLUTION | 143,7/143,34 · 2 kond. · F+G | BEST_DRAWING_READING (katalog wybrał) |
| c-piorkowkach | kontrolny A1 | 80,2/80,16 „MATCHES” · **1 kond.** | 80,2 · `NOT_ASSESSED` (skala z katalogu) · **0; 2,96** · op 24 | skala z katalogu (jak wcześniej) |
| c-jezynach | kontrolny A1 | 101,3/104,29 · 2 kond. | bez zmian | ścisła |

Model powstaje teraz w 21 z 21 przypadków, przed zmianą w 15 z 21. Przybliżone podstawy dostało 6 domów, wszystkie z
nazwaną podstawą i źródłem skali. Domy zapieczętowane nie były ani uruchamiane, ani oglądane.

**Ablacja bez powierzchni zabudowy** (`--strip-facts footprint_area`, A1 F1):

| dom | A1 F1 | teraz | ocena |
|---|---|---|---|
| Jabłonki | 94 m², 1 kondygnacja | 104,5 m², 2 kondygnacje | poprawa: wyzwalacz z rysunku plus kondygnacja przybliżona |
| Lucerna | 8 m² | 8,3 m², `READING_PARTIAL` | **bez poprawy** |
| Rukola | 58 m² | 58,2 m² | **bez poprawy** |

Pozostałe 6 domów deweloperskich bez powierzchni: tak jak z nią.

**Pełne biegi** (6 domów do obejrzenia, cała ścieżka telefonu z OCR, kod sprzed ostatnich dwóch commitów, które
zmieniają tylko flagi pomiaru i wyzwalacz bez katalogu):
- skróty modeli są równe powtórkom;
- `metrics.json` jest identyczny z biegiem bazowym;
- czasy: robinie 5:41, dziewanna 7:37, bursztynki 10:15, diaski 10:03, kalatee 5:52, jałowce 2:57.

Bazowe czasy to 4:31, 6:12, 7:22, 8:18, 5:49 i 2:39, ale tamte biegi szły przy mniejszym obciążeniu maszyny (B2 i testy
działały równolegle). **Przyspieszenia całego biegu nie da się z tego wykazać.**

## Co nadal jest źle

- **Lucerna i Rukola bez liczby z katalogu** nadal dają 8 i 58 m². Odczyt filarów z wyzwalaczem z rysunku do nich nie
  dochodzi: nie ma niezależnej skali pary rozpiętości albo pokrycie się nie zgadza. Nie badano tego do końca.
- **Dziewanna traci 2 kominy.** Kominy wymagają bloku na każdej kondygnacji, a poddasze jest teraz położone
  w przybliżeniu (wspólny obszar z B2).
- **Diaski: 80 % katalogu.** Okno z arkusza dawało 180,3 m², ale jest wypróbowywane po pierwszym odczycie, który staje
  na 74 %. Wybiera wtedy odczyt filarów, a katalog jest tylko raportowany.
- **Głóg: 84 % w skali niepotwierdzonej.** Ani skala z odczytów, ani z katalogu nie jest tu „prawdą”: obie są oznaczone.
- **Okno grubości ścian w ścieżce ścisłej zostało stałe.** Pochodzenie z Marcówek pozostaje (A1 poz. 2); wersja z arkusza
  działa tylko awaryjnie.
- **Klematisy nadal bez dachu.** Przekrój podaje 5,02 m jako najwyższy poziom, odrzucony jako kalenica, a strona nie
  podaje ścianki kolankowej z kątem. Przyczyny nie badano, to raczej domena B2 (kąt i dach).
- **Czas:** wczesnego testu skali przed OCR nie ma, a czytnik wywołań nadal zajmuje ok. 40 % czasu procesora biegu.
- **Pomieszczenia bez drzwi:** rukole 5, inne domy 0–2. Brakuje reguły drzwi tam, gdzie rysunek rysuje skrzydło bez
  przerwy w ściance.
- **Wizualnie nie sprawdzono żadnego modelu.** Nie było podglądu 3D, więc „rozpoznawalność” oceniają tylko liczby.

## Testy

- `npx tsc --noEmit -p tsconfig.json`: czysto.
- `vitest` dla `packages/reconstruction`, `packages/source-metrics`, `packages/analysis-service` i `apps/local-analyzer`:
  zielone.
- `tests/architecture`: te same porażki w kopii przed zmianą i po niej (Android, środowisko Pythona, nazwy domów
  w komentarzach `consult/` i Androida). Żadna nie dotyczy plików B1.
- Nowe testy: `b1-plan-fallbacks.test.ts` (piwnica, raport zamiast odmowy, obrys z konturu) i `b1-measurement.test.ts`.
  W `failure-codes.test.ts` jest blok trybu domyślnego.
- Testy, które opisują regułę ścisłego odczytu (`failure-codes`, `first-success`, `plan-resolution`,
  `source-conflict`, `plan-reread-v351`, `trace`), przechodzą w trybie `approximatePlan: 'OFF'`. Ich niezmienniki
  (co ścisły odczyt nazywa i czego nie buduje) obowiązują dalej.
- `shape-families`: wiersz, który kończy się przybliżeniem nazwanym w wyniku, nie jest „cichy”, więc jest dozwolony
  tak jak odmowa. Cichy, błędny budynek nadal jest zakazany.

## Jak odtworzyć

Zrzuty, powtórki i pomiary są w katalogu tymczasowym (`$SP/b1/`), poza repozytorium:
- `dump.sh <drzewo> <etykieta> <dom…>`: pełny bieg;
- `replay.sh <drzewo> <etykieta> <dom…>`: powtórka z `reuseMetrics`, najwyżej 2 zadania;
- `cmp.py <etykieta>`: porównanie przed i po;
- `rooms.py`: pomieszczenia bez drzwi.

Drzewa to kopie HEAD z własnymi dowiązaniami `@buildapp` (`mktree.sh`). Bajty stron i rysunków nie trafiły do repozytorium.
