# Etap B2 • elewacje, otwory, dachy niższe, lukarny (analizator lokalny)

16 grudnia 2026 · gałąź roboczej kopii B2 od `main` e84ced5a · tylko ścieżka lokalna, bez API i bez płatnych wywołań.

## W skrócie

- **Rejestracja wszystkich 4 elewacji „po pikselach".** Nowy moduł `body-registration.ts` układa bryłę z rzutu i przekroju (ściany każdej bryły, dach główny z kalenicą, spadkiem i końcami), rzutuje ją prostokątnie na każdą ścianę i dopasowuje do niej obraz elewacji: skalę i przesunięcie. Do tego służą linie, które obraz rysuje tam, gdzie bryła je przewiduje (górna krawędź, linia okapu), oraz pas ścian nad terenem. Dzięki temu nie trzeba wymiaru z przekroju, wystarczą proporcje obrazu. Takie widoki mają rodzaj `BODY_OUTLINE`. Każdy taki odczyt jest oznaczony jako `PIXEL_PROPORTION (TRACE_UNCERTAIN)`.
  - Domy do obejrzenia: **z 6 do 16 widoków** (z 3 do 15 z wysokościami) na 16 możliwych.
  - Domy deweloperskie: **z 21 do 35** (z 4 do 30 z wysokościami).
- **Strona elewacji „bocznej".** Obraz jest dopasowywany do obu ścian bocznych. Wygrywa wyraźnie lepsze dopasowanie. Gdy oba są podobne (różnica poniżej 0,08), obie możliwości są nazwane jako pytanie (`AMBIGUOUS`), a zostaje wcześniejsze przypisanie albo kolejność źródła. Wyraźne rozstrzygnięcie zapadło w 4 z 14 domów, w 10 zostało nazwane.
- **Otwory „założone" mniej niż o połowę.**
  - Domy do obejrzenia: **z 36/71 (51 %) do 14/71 (20 %)**.
  - Domy deweloperskie: **z 29/130 (22 %) do 15/131 (11 %)**.
  - Wysokości i parapety pochodzą teraz z obrazu elewacji. Przykład: tylne przeszklenia w jałowcach sięgają podłogi, a nie mają parapetu 0,9 m.
- **`ENTRANCE_DOOR` tylko na parterze i w rozmiarze drzwi.** Drzwi wyżej i otwory szersze niż 1,5 m dostają `BALCONY_DOOR`.
  - Domy do obejrzenia: **z 18 do 8** modułów.
  - Domy deweloperskie: **z 29 do 17**.
  - W kalateach zniknęły „drzwi" o szerokości 4,6 i 5,6 m na poddaszu.
- **Dach niższy.** Jeżeli strona podaje drugi kąt („nachylenie 42 st., 24 st."), niższa bryła, której elewacje nie pokazują jako płaskiej, dostaje dach dwuspadowy pod tym kątem, a nie płaskie pudło. Jest to `DISPLAY_ASSUMPTION` z powodem i pytaniem. Zadziałało w dziewannie: płaskich dachów zastępczych ubyło z 6 do 5 w 4 domach do obejrzenia.
  - W pozostałych domach elewacje nadal nie rozstrzygają kształtu niższego dachu. Zostaje płaski dach z konwencji, nazwany.
- **Lukarny: 0 zbudowanych.** Ścieżka jest już podłączona: czytnik ma wygładzanie dachówki i bramkę „szczyt skrzydła, nie lukarna", a kandydaci trafiają do istniejącego wykonawcy `ADD_DORMER`. Wykonawca odrzucił jednak każdego kandydata (szczegóły niżej). Uczciwy wynik: **0 z 0**, bez zmiany względem A2.
- **Rama szczytowa przy kalenicy w obu osiach.** Rama powstaje tylko tam, gdzie rzut rysuje jej ściany boczne (returns). Marcówki bez zmian (2 ramy, model identyczny bajt w bajt). Dziewannie dostały 1 ramę, której nie zweryfikowałem.
- **Marcówki: skrót modelu identyczny** z punktem wyjścia (`8fa676de…`).

## Co się zmieniło w kodzie

| Plik | Zmiana |
|---|---|
| `packages/reconstruction/src/v2/body-registration.ts` (nowy) | Zarys bryły widziany z każdej strony (`facadeOutline`). Kolumnowe sumy obrazu i pola odległości od linii: górnej krawędzi na tle lub koronach drzew oraz linii między dwoma materiałami. Dopasowanie skali i przesunięcia (`fitOutline`). Wybór strony dla dwóch elewacji bocznych (`chooseSideAssignment`). Wersja `1.0.0`. |
| `reconstruct-v2.ts` blok G1d | Rejestracja `BODY_OUTLINE` dla każdej elewacji bez rejestracji z wysokościami: odrzuconej przez kalenicę, zarejestrowanej tylko po narożnikach albo bez strony. Jedna elewacja na ścianę. Rejestracja wcześniejsza (sylwetka, narożniki) ogranicza zakres szukania (±10 % skali, ±8 % szerokości). Próg przyjęcia to wynik 0,6. Rejestracja jest zapisywana w krokach jako `PIXEL_PROPORTION (TRACE_UNCERTAIN)`. |
| `facade-openings.ts`, `execute.ts` | Nowy rodzaj widoku `BODY_OUTLINE`, w rankingu zaraz po `SILHOUETTE`. Jest zakotwiczony na dachu (`roofAnchored`), więc czytniki opisu lokalnego mogą go używać. |
| `attached-roof-form.ts` | Bryła stojąca **za** inną i nie wyższa od jej ścian już jej nie zasłania. Dotąd przesłaniała ją każda bryła w tym samym pasie. |
| `reconstruct-v2.ts` (dachy przy bryłach) | Drugi kąt ze strony dla niższej bryły (`statedRoofPitches` w `source-metrics`, przekazywany przez `run.ts`) jako `ASSUMED_FOR_RENDERING` z pytaniem. |
| `reconstruct-v2.ts` blok I, `building.ts`, `emit.ts`, `assembly-closure.ts`, `facade.ts` | Rama szczytowa na końcach kalenicy X (WEST/EAST) i Z. Wymagane są ściany boczne ramy w rzucie. Pas tynku, który biegnie do dołu skanu, to sam szczyt, a nie deska. Koniec kalenicy czytany jako HIP nie dostaje ramy. |
| `model/src/joinery.ts` | `doorModule`: drzwi na kondygnacji ≥ 1,2 m nad parterem albo szersze niż 1,5 m dostają `BALCONY_DOOR` z powodem. Wartość `usage: ENTRANCE` podana przez źródło zostaje. |
| `analysis-service/src/describe/dormers.ts` (1.1.0) | Kolor dachu liczony na obrazie wygładzonym (mniej więcej rozmiar dachówki). Niebo rozpoznawane na obrazie surowym. Próbki dachu z górnej części pasa, bez nieba w narożach dachu kopertowego. |
| `local-describer.ts` (1.1.0) | Kandydat na lukarnę idzie do wykonawcy `ADD_DORMER` (`MEDIUM`, wysokość według rzędów okapu i kalenicy), chyba że model ma już nad tym miejscem szczyt zwrócony ku tej stronie (`wingUnder`, znany fałszywy odczyt z L1). |
| Wersje | `SOLVER_V2_VERSION` 2.45.0 → **2.46.0**. **Uwaga: B1 też podbił do 2.46.0.** Przy scalaniu trzeba nadać jedną z nich 2.47.0. Opis lokalny i czytnik lukarn mają wersję 1.1.0. |
| Testy (syntetyczne) | `reconstruction/test/body-registration-b2.test.ts`, `model/test/entrance-door-b2.test.ts`, `analysis-service/test/dormers-b2.test.ts`, `source-metrics/test/stated-roof-pitches-b2.test.ts`. |
| `research/b2-elevations/run.ts` | Narzędzie badawcze (zrzut i powtórka jak w A1). Zapisuje to samo co `l1/local-run.ts` oraz `facade.json` i `debug.txt`. Wyniki trafiają tylko poza repozytorium. |

## Wyniki: przed i po

Ta sama ścieżka telefonu. Zrzut pełnego biegu z kodu e84ced5a, potem powtórka z `reuseMetrics` (A1 sprawdził, że powtórka jest wierna). Domy do obejrzenia zrzuciłem od nowa (`$SP/b2/dump`). Domów zapieczętowanych **nie uruchamiałem i nie oglądałem**. „Widoki" to widoki elewacji wpięte w odczyt otworów, w nawiasie liczba widoków z wysokościami.

| Dom | Widoki | Otwory założone | `ENTRANCE_DOOR` | Dachy | Kominy | Okna dach. | Ramy |
|---|---|---|---|---|---|---|---|
| robiniach (obejrzany) | 2 (1) → 4 (4) | 2/12 (17 %) → 1/12 (8 %) | 5 → 4 | FLAT* + HIP → bez zmian | 0→0 | 2→2 | 0→0 |
| dziewannie (obejrzany) | 2 (1) → 4 (3) | 6/16 (38 %) → 4/16 (25 %) | 2 → 1 | FLAT* + GABLE → GABLE + **GABLE 24° (założony)** | 2→2 | 6→6 | 0→1 |
| kalateach (obejrzany) | 1 (1) → 4 (4) | 18/31 (58 %) → 9/31 (29 %) | 11 → 3 | 3×FLAT* + HIP → bez zmian | 1→1 | 2→2 | 0→0 |
| jalowcach (obejrzany) | 1 (0) → 4 (4) | 10/12 (83 %) → 0/12 (0 %) | 0 → 0 | FLAT* + GABLE → bez zmian | 2→2 | 0→0 | 0→0 |
| marcowki | 4 (4) → 4 (4) | 0/12 → 0/12 | 3 → 3 | bez zmian (**model identyczny**) | 2→2 | 3→3 | 2→2 |
| bakopy | 4 (0) → 4 (4) | 5/19 (26 %) → 0/19 | 9 → 4 | bez zmian | 0→0 | 0→0 | 0→0 |
| lucernie | 2 (0) → 4 (4) | 1/12 → 1/13 | 2 → 1 | bez zmian | 2→2 | 1→2 | 0→0 |
| rukoli | 0 (0) → 4 (4) | 4/18 (22 %) → 2/18 (11 %) | 5 → 2 | bez zmian | 1→2 | 5→5 | 0→0 |
| werbenach | 2 (0) → 4 (4) | 0/16 → 0/16 | 3 → 2 | bez zmian | 1→1 | 3→4 | 0→0 |
| jablonkach | 2 (0) → 4 (4) | 5/14 (36 %) → 2/14 (14 %) | 0 → 0 | bez zmian | 1→1 | 1→1 | 0→0 |
| klematisach | 2 (0) → 4 (2) | 7/13 (54 %) → 6/13 (46 %) | 2 → 0 | (bez dachu) | 0→0 | 0→0 | 0→0 |
| narcyzach | 3 (0) → 3 (1) | 1/8 → 1/8 | 0 → 1 | bez zmian | 2→2 | 0→0 | 0→0 |
| zefirantach | 2 (0) → 4 (3) | 6/18 (33 %) → 3/18 (17 %) | 5 → 4 | bez zmian | 2→2 | 4→4 | 0→0 |
| c-piórkówki (kontrola A1) | 2 (0) → 4 (2) | 9/9 → 9/9 | 0 → 0 | bez zmian | 0→0 | 0→0 | 0→0 |
| c-jeżyny (kontrola A1) | 2 (0) → 2 (2) | 4/10 (40 %) → 2/10 (20 %) | 1 → 1 | bez zmian | 1→1 | 4→5 | 0→0 |

Lukarny: 0 → 0 we wszystkich domach. Pola zabudowy i kondygnacje się nie zmieniły (to zakres B1). Liczby okien dachowych i kominów zmieniają się tam, gdzie nowe widoki przeszły przez czytniki dachu.

Bursztynkach i diaskiach nadal kończą się stopem na rzucie (zakres B1), więc nie mają tu wiersza.

### Rozpoznawalność (podglądy 3D obok elewacji ze strony)

Podglądy zrobiłem przeglądarką BuildWorld (kopia `capture-preview.mjs`) dla stanu przed i po: `$SP/b2/shots/{base,final}-<dom>.jpg`. Nakładki dopasowania zarysu na elewacje są w `$SP/b2/ov/`.

| Dom | Ocena A2 | Ocena po B2 | Co się zmieniło / co dalej przeszkadza |
|---|---|---|---|
| jalowcach | częściowo | **częściowo, bliżej** | Tył: cztery przeszklenia od podłogi w modułach drzwi balkonowych zamiast okien z parapetem. Front: duże okno, wejście z drewnem, brama. Nowy błąd: ściany dostały ciemny kolor z odczytu elewacji, a front na stronie jest w większości biały. Nadal brak zadaszenia z lamelami. Ściany są za wysokie (6,16 m, zakres B1). |
| robiniach | częściowo | częściowo | 4 z 4 elewacji z wysokościami, 1 otwór założony. Lukarny („jaskółki") nadal nie powstają, nie ma kominów. Okap modelu (4,23 m) jest o ok. 1 m wyżej niż na elewacji. |
| kalateach | nie | nie | Mniej fałszywych drzwi i założonych otworów. Bryła poddasza pozostaje płaskim pudłem, skrzydło garażu ma płaski dach (model bryły, zakres B1 i niżej). |
| dziewannie | nie | nie | Garaż ma dach spadzisty pod kątem 24° ze strony (na rysunku to dach jednospadowy, w modelu dwuspadowy). Parter z poddaszem nadal zlane w ścianę 11 m (zakres B1). |

## Czego nie udało się zrobić i dlaczego

1. **Lukarny.** Czytnik znajduje kandydatów w robiniach (przód i tył), werbenie (2) i narcyzach. Wykonawca `ADD_DORMER` odrzuca je jednak bramką źródła (`SOURCE_SHOWS_NO_DORMER`, z ≈ 0) albo jako `NOT_ON_THE_SLOPE`. Z nakładek na obraz wynika przyczyna: pas dachu, w którym czytnik szuka czoła lukarny, leży za wysoko. W robiniach okap modelu (4,23 m) i rejestracja dają rząd okapu przy wierzchołku lukarny, a nie przy jej podstawie. Dalszy krok: czytać rząd okapu z linii materiałowej, którą wyznacza już `body-registration`, a nie z modelu. Bramkę wykonawcy trzeba wtedy sprawdzić na tym samym pudełku.
   - Lukarny „wole oko" (łukowej) **nie dodałem do katalogu.** To nowy typ w `model/schema.ts` i `layoutDormer`. Zostaje jako następny krok.
2. **Dachy niższe bez drugiego kąta na stronie** (kalateach, robiniach, jalowcach) zostają płaskie z konwencji. `readBodyTop` nadal widzi bryłę tylko na tle nieba. Bryła na tle wyższej ściany głównej wymaga czytania linii materiałowej i to jest następny krok.
   - Kształt dachu: dach jednospadowy (dziewannie) i niższy dach kopertowy (kalateach) nie są budowane. Model buduje tylko dach dwuspadowy z istniejącej ścieżki `attachedGableLayout`.
3. **Kominy.** W robiniach jest 0 z 3. Nie zajmowałem się tym.
4. **Wejście we wnęce** (jalowcach, kalateach). Rejestracja go nie dodaje, a czytnik skanu elewacji nie dodaje brakujących otworów.
5. **Kolor ścian** z nowo zarejestrowanych widoków bywa jednym kolorem dla całego domu. W jalowcach front wyszedł ciemny. Nie poprawiałem tego.
6. **Strona elewacji bocznej** w 10 z 14 domów jest nierozstrzygnięta. To oczekiwane przy symetrycznych szczytach, a oba odczyty są nazwane. Poprawności przypisania nie sprawdziłem na rzutach.

## Testy i sprawdzenia

- `npx tsc --noEmit -p tsconfig.json`: zielone.
- `npx vitest run packages/reconstruction packages/model packages/analysis-service packages/geometry packages/source-metrics tests/architecture`: 3702 testów przeszło, 14 nie przeszło. Wszystkie 14 nie przechodzi też na niezmienionym e84ced5a w tym samym środowisku. Są to testy architektury: `analyzer-api` 1, `android` 4, `generalization` 1, `presentation` 5, `research-isolation` 3. Wynikają z braku plików Androida w kopii roboczej i z istniejących komentarzy. Nowych porażek nie ma.
  - Pierwszy bieg pokazał porażki `INTERNAL_ERROR` w `analysis-service`. Wynikały z tego, że w trakcie biegu edytowałem źródła. Powtórzony bieg na stabilnym kodzie: 0 nowych porażek.
- Nowe testy (syntetyczne obrazy, bez rysunków wydawcy) są wymienione w tabeli wyżej.

## Czas

- Pełny bieg ścieżką telefonu (robiniach, zrzut z OCR, kod B2): **3:25, szczyt 1044 MiB**. W A2 ten sam dom zajął 4:20 przy innym obciążeniu maszyny. Wynik zgadza się z powtórką.
- Powtórka (rekonstrukcja, opis, weryfikacja) jest o 0–8 s dłuższa na dom: 14–38 s po zmianach wobec 10–42 s przed. Na każdą dopasowywaną elewację przypada liczenie sum kolumnowych i pól linii.
- Maszyna była współdzielona z B1. Uruchamiałem najwyżej 2 biegi naraz. Telefonu nie mierzyłem.

## Czego nie sprawdzono

- Domów zapieczętowanych (zgodnie z protokołem).
- Telefonu i Androida.
- Pozycji i szerokości pojedynczych otworów wobec wymiarów rysunku. Porównywałem rodzaj, wysokość i stan „założony".
- Poprawności przypisania lewa/prawa tam, gdzie wynik nazwano jako niejednoznaczny.
- Ramy w dziewannie wobec elewacji.
- Nakładki rejestracji obejrzałem dla jalowcach, robiniach, kalateach i bakopy. Dla pozostałych domów sprawdziłem tylko liczby.

## Jak odtworzyć

Ścieżki skryptów w `$SP/b2` (katalog tymczasowy, poza repozytorium):

```bash
JOBS=2 $SP/b2/run.sh dump dump robiniach jalowcach kalateach dziewannie
EXTRA=--debug JOBS=2 $SP/b2/run.sh replay final2 <dom>...
$SP/b2/sc.sh final2 <dom>...
node $SP/b2/tools/overlay.cjs out/final2/<dom> <zrzut> <cache> ov/<dom>   # nakładka zarysu na elewację
$SP/b2/preview.sh final2 <dom>                                         # podgląd 3D
```
