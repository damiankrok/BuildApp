# Etap A2 • analizator lokalny na nowych domach (holdout)

15 grudnia 2026 · gałąź `a2-holdout-eval` od `main` 90a4fbae · kod analizatora **bez zmian** (to jest pomiar, nie poprawka)

## W skrócie

- Na 9 domach, na których analizator był rozwijany, powstaje model w **9 z 9** przypadków. Na 12 nowych domach powstał w **7 z 12** (58 %). Wszystkie 5 porażek zatrzymało się na odczycie rzutu parteru (skala, obrys albo rozpoznanie ścian), zanim powstała jakakolwiek bryła.
- Pole zabudowy mieści się w 6 % od liczby z katalogu w **6 z 9** domów deweloperskich i w **4 z 12** nowych.
- **Lukarn (w tym „jaskółek”) analizator lokalny nie zbudował ani razu**, w żadnym z 16 ukończonych modeli. Ma do tego gotowy moduł i czytnik, ale czytnik nie zadziałał ani razu.
- **Każdy ukończony nowy dom (7 z 7)** dostał co najmniej jeden zastępczy płaski dach „założony” (`ASSUMED`, „wysokość = wysokość kondygnacji”). Wśród domów deweloperskich stało się tak w 2 z 9. Tam, gdzie dom ma dach na dwóch poziomach (garaż niżej, skrzydło niżej), niższa część wychodzi płaska, nawet gdy na stronie jest spadzista.
- Okna, drzwi, bramy, okna dachowe, kominy, ściany i dachy główne powstają jako moduły. W 4 nowych domach, które obejrzałem, główny problem to brakujące elementy i elementy złego rodzaju, a nie elementy bez modułu.
- Czas: od 3,4 do 8,6 min na dom, pamięć szczytowa ok. 1 GiB. Od 83 do 89 % czasu zajmuje odczyt wymiarów (OCR) z rzutów. Te pomiary pochodzą z serwera współdzielonego z innym zadaniem, nie z telefonu.

Ten wynik **nie** jest oceną całej oferty ARCHON. To 12 domów wybranych celowo tak, żeby się od siebie różniły.

## Jak wybrano domy

Lista z adresami i powodami wyboru jest w [`research/source-to-model/holdout/houses.tsv`](../research/source-to-model/holdout/houses.tsv). Zapisałem ją w commicie 545b49ac, **przed** pierwszym uruchomieniem analizatora na którymkolwiek z tych domów.

1. Punktem wyjścia była pula adresów ARCHON z `holdout/pool.txt`. Odrzuciłem z niej:
   - każdą „rodzinę” projektu z list `holdout/excluded-families*.txt`;
   - każdą rodzinę, której adres pojawia się gdziekolwiek w repozytorium albo w pamięciach podręcznych wcześniejszych etapów. Razem 408 rodzin, w tym domy z „podobnych projektów” na stronach deweloperskich;
   - bliźniaki, szeregowce, domy dwurodzinne i budynki, które nie są domami.
2. Z tego, co zostało, wylosowałem kolejność według stałego ziarna (`sha256('A2-holdout-candidates:'+url)`) i wziąłem po jednym adresie z rodziny.
3. Przeczytałem 147 stron kandydatów: rodzaj domu, opis dachu, kąt nachylenia, garaż, opis. Przy kilkunastu obejrzałem też główną wizualizację. Z tego zbioru wybrałem 12 domów tak, żeby się różniły.

Zakres zbioru:

- **Rodzaje domów:** parterowe (4), z poddaszem (7), piętrowy (1). Trzy domy mają piwnicę, czego nie ma żaden dom deweloperski.
- **Dachy:**
  - dwuspadowe (6) i kopertowe (4), płaskie (2);
  - dachy o dwóch kątach albo dwóch wysokościach (dziewannie, ipomeach, kalateach, jalowcach);
  - lukarny dwuspadowe i lukarny ścienne („jaskółki”) w robiniach, kalateach, dabrowkach i ipomeach;
  - lukarna skrzynkowa z płaskim dachem (bursztynkach) oraz nowoczesne lukarny skrzynkowe/pulpitowe (andromedach).
- **Garaże:** bez garażu (3), garaż przyklejony (4), garaż w bryle (5).
- **Wielkość:** od 60 m² (andromedach) do 290 m² (kliwiach).

„Jaskółkę” rozumiem tak jak w [ADR-H7](../docs/ADR-H7-DIFFICULT-ROOFS-THROUGH-THE-API.md): to lukarna ścienna, której czoło jest przedłużeniem ściany elewacji, zwykle nad wejściem. **Lukarny typu „wole oko” (łukowej) nie znalazłem** wśród 147 kandydatów. Najbliżej są dwuspadowe lukarny z łukowymi oknami w dabrowkach. Takiej lukarny ten test więc nie sprawdza.

**Podział:**

- **6 domów „do obejrzenia”**: robiniach, dziewannie, bursztynkach, diaskiach, kalateach, jalowcach. Ich błędy opisuję szczegółowo.
- **6 domów „zapieczętowanych”**: andromedach, kliwiach, galuszkach, plumeriach, ipomeach, dabrowkach. Dla nich podaję wyłącznie liczby. Nie oglądałem ich rysunków, modeli ani podglądów i nie szukałem przyczyn błędów. Mają zostać nietknięte dla etapu poprawek.

## Jak uruchomiono

- **Ścieżka telefonu, offline.** Strony pobrała zwykła akwizycja analizatora (`acquire.sh`, ta sama lista dozwolonych hostów). Analiza odtwarzała je potem z pamięci podręcznej przez [`l1/local-run.ts`](../research/source-to-model/l1/local-run.ts) wywołany z [`holdout/run-all.sh`](../research/source-to-model/holdout/run-all.sh): `runAnalysis` jak w `apps/local-analyzer`, lokalny OCR i klasyfikator obrazów, lokalny opis (`DESCRIBE=ON`, tak jak na telefonie), bez kluczy API i bez płatnych wywołań. Bajty stron i rysunków zostały w katalogu tymczasowym, poza repozytorium.
- **Równoległość i pomiar.** Najwyżej 2 analizy naraz. Czas i pamięć mierzyło `/usr/bin/time -v`. Na tej samej maszynie (4 vCPU) przez cały czas działało równolegle inne zadanie z dwoma procesami analizatora. Czasy są więc zawyżone i porównywalne tylko między sobą.
- **Porównanie ze stroną.** Model odczytuje [`holdout/inventory.py`](../research/source-to-model/holdout/inventory.py) wprost z `model.json`, `scene.json`, `trace.json`, `audit.json` i `local-describe.json`. Nie zgaduje niczego z nazw. Pole zabudowy to pole płyt kondygnacji stojącej na poziomie ±0 (piwnica się nie liczy).
- **Domy deweloperskie** uruchomiłem tym samym kodem na ich dotychczasowych pamięciach podręcznych.
- **Podglądy 3D** domów do obejrzenia zrobiło narzędzie z repozytorium `research/analyzer-005v-facade/capture-preview.mjs` (przeglądarka BuildWorld, Three.js). Użyłem kopii w katalogu tymczasowym, z jawną ścieżką do przeglądarki, bo zainstalowana wersja Chromium różni się od oczekiwanej. Podglądy porównałem z wizualizacją i elewacjami ze strony. Obrazy nie trafiły do repozytorium.
- **Wznowione analizy.** Kolejka analiz została raz przerwana przez limit czasu zadania w tle. Dwie przerwane analizy (bursztynkach, diaskiach) uruchomiłem ponownie od zera. Wszystkie 12 domów przeszło cały bieg i żadnego nie pominąłem.

## Wyniki: nowe domy

„Zabudowa” to pole parteru modelu wobec liczby z katalogu. Gwiazdka przy dachu oznacza dach zastępczy `ASSUMED`. Kąty dachu w modelu są przepisane z opisu na stronie („nachylenie 42 st.”), a nie zmierzone z rysunku. Zgodność kąta nie świadczy więc o jakości odczytu rysunku.

| Dom | Zbiór | Wynik | Czas | Pamięć | Wycinki OCR | Kondygnacje model / rzuty | Zabudowa model / strona (błąd) | Dach na stronie | Dach w modelu | Lukarny | Kominy | Okna dach. | Otwory zewn. (w tym założone) | Rozpoznawalny? |
|---|---|---|---:|---:|---:|---|---|---|---|---:|---:|---:|---|---|
| robiniach | obejrzany | model | 4:20 | 1012 MiB | 627 | 2 / 2 | 88,31 / 86,65 (+1,9 %) | kopertowy 42° | kopertowy 42° + płaski* | 0 | 0 | 2 | 12 (2) | częściowo |
| dziewannie | obejrzany | model | 5:58 | 1025 MiB | 818 | 2 / 3 (piwnica), **brak parteru na ±0** | 104,13 / 126,84 (−17,9 %)¹ | dwuspadowy 42° i 24° | dwuspadowy 42° + płaski* | 0 | 2 | 6 | 16 (6) | nie |
| bursztynkach | obejrzany | **stop: ściany** | 7:31 | 1050 MiB | – | – | – | dwuspadowy 37° | – | – | – | – | – | brak modelu |
| diaskiach | obejrzany | **stop: skala** | 8:39 | 1050 MiB | – | – | – | płaski, piętrowy | – | – | – | – | – | brak modelu |
| kalateach | obejrzany | model | 7:04 | 1044 MiB | 948 | 2 / 2 | 138,75 / 165,14 (−16,0 %) | kopertowy 38° | kopertowy 38° + 3 × płaski* | 0 | 1 | 2 | 31 (18) | nie |
| jalowcach | obejrzany | model | 3:36 | 1009 MiB | 613 | 1 / 1 | 202,09 / 202,19 (−0,05 %) | dwuspadowy 30° | dwuspadowy 30° + płaski* | 0 | 2 | 0 | 12 (10) | częściowo |
| andromedach | zapieczętowany | **stop: skala** | 5:44 | 1056 MiB | – | – | – | dwuspadowy 40° | – | – | – | – | – | – |
| kliwiach | zapieczętowany | **stop: obrys** | 5:20 | 987 MiB | – | – | – | dwuspadowy 35° | – | – | – | – | – | – |
| galuszkach | zapieczętowany | model | 4:33 | 1081 MiB | 752 | 1 / 1 | 233,71 / 239,40 (−2,4 %) | kopertowy 30° | kopertowy 30° + płaski* | 0 | 1 | 0 | 14 (7) | nie oceniano |
| plumeriach | zapieczętowany | model | 3:23 | 988 MiB | 576 | 1 / 1 | 105,00 / 110,46 (−4,9 %) | płaski | płaski* | 0 | 0 | 0 | 11 (1) | nie oceniano |
| ipomeach | zapieczętowany | **stop: pole parteru** | 6:10 | 1058 MiB | – | – | – | dwuspadowy 40° i 35° | – | – | – | – | – | – |
| dabrowkach | zapieczętowany | model | 7:13 | 1010 MiB | 1080 | 3 / 3 (z piwnicą) | 131,22 / 161,59 (−18,8 %) | kopertowy 38° | kopertowy 38° + 2 × płaski* | 0 | 0 | 2 | 26 (13) | nie oceniano |

¹ W dziewannie nie ma kondygnacji na poziomie ±0. Wartość 104,13 m² to płyta najniższej kondygnacji modelu.

Komunikaty zatrzymania:

- **bursztynkach:** „99 komórek rzutu jest zamkniętych, ale każdy obszar ogranicza kreska, a nie ściana”.
- **diaskiach:** skala nierozstrzygnięta. Głos strony daje 3,41 cm/px, pięć niezależnych odczytów 2,81 cm/px. Parter w modelu miał 131,46 m² przy 177,8 m² w katalogu.
- **andromedach:** skala nierozstrzygnięta. Parter w modelu miał 8,97 m² przy 60,01 m² w katalogu.
- **kliwiach:** obrys nieustalony. Dwa odczyty dają 342 i 374 m² i się wykluczają.
- **ipomeach:** parter wyszedł na 86,69 m² przy 134,63 m² w katalogu. Wszystkie 23 inne odczyty rzutu odrzucono.

## Wyniki: domy deweloperskie (ten sam kod)

| Dom | Wynik | Czas | Pamięć | Wycinki OCR | Kondygnacje | Zabudowa (błąd) | Dach w modelu | Lukarny | Kominy | Okna dach. | Otwory zewn. (założone) | Elewacje zarejestrowane |
|---|---|---:|---:|---:|---|---|---|---:|---:|---:|---|---|
| marcowki | model | 6:37 | 1041 MiB | 1063 | 2 / 2 | 130,71 / 131,16 (−0,3 %) | dwuspadowy 40° + płaski z przekroju (`SOURCE_EXACT`) | 0 | 2 | 3 | 12 (0) | 4 z 4 |
| bakopy | model | 4:44 | 1016 MiB | 821 | 1 / 1 | 226,54 / 227,89 (−0,6 %) | przenikające dwuspadowe 35° | 0 | 0 | 0 | 19 (5) | 4 z 4 |
| lucernie | model | 7:01 | 1040 MiB | 651 | 2 / 2 | 95,16 / 97,92 (−2,8 %) | dwuspadowy 42° | 0 | 2 | 1 | 12 (1) | 0 z 3 |
| rukoli | model | 5:53 | 967 MiB | 610 | 2 / 2 | 108,41 / 114,51 (−5,3 %) | kopertowy 40° + 2 × płaski* | 0 | 1 | 5 | 18 (4) | 0 z 2 |
| werbenach | model | 5:51 | 1045 MiB | 789 | 2 / 2 | 115,31 / 115,08 (+0,2 %) | kopertowy 42° + płaski* | 0 | 1 | 3 | 16 (0) | 0 z 4 |
| jablonkach | model | 6:10 | 1036 MiB | 918 | 2 / 2 | 104,49 / 104,81 (−0,3 %) | dwuspadowy 40° | 0 | 1 | 1 | 14 (5) | 1 z 2 |
| klematisach | model | 4:27 | 1001 MiB | 617 | 2 / 2 | 79,02 / 90,52 (−12,7 %) | **brak dachu** | 0 | 0 | 0 | 13 (7) | 0 z 3 |
| narcyzach | model | 5:00 | 1091 MiB | 857 | 2 / 2 | 85,32 / 91,68 (−6,9 %) | dwuspadowy 35° | 0 | 2 | 0 | 8 (1) | 1 z 4 |
| zefirantach | model | 5:53 | 1026 MiB | 1185 | 2 / 2 | 126,57 / 138,25 (−8,4 %) | kopertowy 42° | 0 | 2 | 4 | 18 (6) | 1 z 4 |

Wyniki pierwszych sześciu domów zgadzają się z [audytem v11](AUDYT_ANALIZATORA_V11.md). Klematisach, narcyzach i zefirantach (L1) nadal są słabe: dom bez dachu albo parter mniejszy o 7–13 %.

## Różnica dev → holdout (sygnał przeuczenia)

| Miara | Dev (9) | Holdout (12) |
|---|---:|---:|
| Powstał model | 9 / 9 (100 %) | 7 / 12 (58 %) |
| Pole zabudowy w ±6 % | 6 / 9 (67 %) | 4 / 12 (33 %); 4 z 7 ukończonych |
| Liczba kondygnacji jak w rzutach | 9 / 9 | 6 / 7 ukończonych (dziewannie: piwnica rozbiła łańcuch kondygnacji) |
| Rodzaj dachu głównego jak na stronie | 8 / 9 (klematisach bez dachu) | 7 / 7 ukończonych |
| Dom z co najmniej jednym zastępczym płaskim dachem `ASSUMED` | 2 / 9 | **7 / 7** |
| Otwory zewnętrzne o położeniu lub rozmiarze „założonym” | 29 / 130 (22 %) | **57 / 122 (47 %)** |
| Zbudowane lukarny | 0 | 0 |
| Rama szczytowa / pas elewacyjny | tylko w Marcówkach | 0 / 7 |
| Elewacje zarejestrowane do odczytu wysokości | 11 z 36 widoków (31 %) | 10 z 28 widoków (36 %) |

**Wnioski:**

- **Główna luka to odczyt rzutu.** Cztery z pięciu stopów to rodzaje rysunków, których nie ma w zbiorze deweloperskim:
  - nowoczesne rzuty ze ścianami w jasnoszarym konturze i czarnymi tylko filarami (bursztynkach);
  - spór o skalę rozstrzygany głosem strony (diaskiach, andromedach);
  - obrys z dużymi przeszkleniami, który można zamknąć na dwa sposoby (kliwiach).
- **Druga luka to dach złożony.** Zbiór deweloperski miał głównie jedną bryłę pod jednym dachem. Każdy nowy dom z niższą częścią dostał płaski dach zastępczy.
- **Marcówki są najbardziej „dostrojonym” domem.** Mają:
  - jako jedyny dom 0 założonych otworów;
  - komplet 4 zarejestrowanych elewacji (oprócz bakopy);
  - jedyny płaski dach z przekroju (`SOURCE_EXACT`);
  - jedyne ramy szczytowe i pasy (`linearSolid`).

  Żadna z tych czterech cech nie pojawiła się na nowych domach. Na pozostałych domach deweloperskich też prawie wcale.
- **Rejestracja elewacji nie jest luką dev/holdout.** Słaba jest wszędzie poza Marcówkami i Bakopami.

## Katalog błędów

Liczba w nawiasie podaje, ile domów zbioru holdout dotyczy dany błąd. Szczegóły i przykłady pochodzą wyłącznie z domów „do obejrzenia”. Domy zapieczętowane wchodzą do liczb tylko tam, gdzie błąd widać w samej tabeli liczb (stop, pole, rodzaj dachu, liczniki).

1. **Skala rzutu nierozstrzygnięta (2 domy: diaskiach, andromedach; stop).**
   - Diaskiach ma na rzucie czytelne wymiary całkowite 1400 i 1640 cm poza obrysem.
   - Pięć niezależnych odczytów zgadza się na 2,81 cm/px, a „głos strony” daje 3,41 cm/px. Reguła „przewaga dwukrotna” nie pozwala zmienić głosu, więc analiza kończy się stopem.
2. **Ściany niewidoczne dla segmentacji (1 dom: bursztynkach; stop).**
   - Ściany zewnętrzne są narysowane cienkim konturem z jasnym wypełnieniem. Czarne są tylko filary przy narożach i otworach.
   - Segmentacja zakłada ściany jako ciemne pasma, więc wszystkie 99 zamkniętych obszarów odrzuciła jako „kreskę”.
   - Ten styl rysunku nie występuje w zbiorze deweloperskim.
3. **Obrys niejednoznaczny przy dużych przeszkleniach (1 dom: kliwiach; stop).** Brak szczegółów, bo dom jest zapieczętowany.
4. **Pole parteru niezgodne z katalogiem (stop w ipomeach; bez stopu w dziewannie, kalateach i dabrowkach).**
   - **Kalateach:** −16 %, a w śladzie jest wpis `BODY_MISSING_FROM_MODEL`. Część bryły (skrzydło przy garażu) wypadła z modelu.
   - Analizator zbudował model, mimo że różnica przekracza 15 %. Brama z „Partial” nie zatrzymuje takiego wyniku.
5. **Kondygnacje i piwnica (1 dom: dziewannie, model błędny; 3 domy holdout mają piwnicę).**
   - W dziewannie rzut piwnicy jest poprawnie rozpoznany jako `BASEMENT`. Mimo to model ma kondygnację na −5,31 m i drugą na −2,51 m o wysokości 11,18 m.
   - Parteru na poziomie ±0 nie ma, a parter z poddaszem zlały się w jedną wysoką skrzynkę.
   - Żaden dom deweloperski nie ma piwnicy.
6. **Dach na kilku poziomach zamieniony w płaski dach zastępczy (7 z 7 ukończonych).**
   - W dziewannie dach garażu ma na stronie podany kąt 24°, a w modelu jest płaski.
   - W kalateach niższy dach kopertowy nad garażem stał się płaskim pudłem, a z dachu głównego wystaje płaska skrzynka poddasza.
   - W robiniach płaska nakładka powstała z tylnej części pod tym samym dachem kopertowym.
   - W jalowcach płaski dach nad garażem jest akurat poprawny, ale nadal „założony”.
   - Drugi kąt podany na stronie („42 st., 24 st.”) nie jest wykorzystywany.
   - Naczółków (dziewannie) model nie rozpoznaje.
7. **Lukarny i „jaskółki” nie powstają w ogóle.**
   - Robiniach ma 3 lukarny (2 ścienne nad wejściem i od ogrodu, 1 boczną), dziewannie ma 1, kalateach 2. Model nie ma żadnej.
   - Lokalny czytnik lukarn odmówił odczytu za każdym razem. Kody: `NO_ROOF_BAND` (pas dachu na elewacji jest jednolity w 37–54 %, a próg jest wyższy, bo lukarny ten pas przerywają), `NONE_READ` i `VIEW_WITHOUT_HEIGHTS`.
   - Tak samo jest na domach deweloperskich: 0 lukarn na 9 domów.
8. **Otwory: rodzaj i położenie.**
   - **Wejście w podcieniu lub wnęce znika z frontu (3 z 4 obejrzanych: dziewannie, kalateach, jalowcach).** Jako `ENTRANCE_DOOR` występują za to drzwi boczne i tarasowe.
   - **„Drzwi wejściowe” wszędzie (6 z 7 ukończonych, 26 modułów).** Każde drzwi zewnętrzne, które nie są bramą ani drzwiami balkonowymi, dostają moduł `ENTRANCE_DOOR`. W kalateach jest 11 takich modułów, w tym otwory o szerokości 4,6 i 5,6 m na poddaszu.
   - **Okna „założone” (47 % otworów holdout).** Na przykład w jalowcach przeszklenia od podłogi do sufitu wyszły jako okna z parapetem 0,9 m.
   - **Boczne elewacje ARCHON („elewacja boczna”) nie mają strony** (`SIDE_UNSPECIFIED`), więc nigdy nie są rejestrowane. W robiniach i kalateach analizator miał tylko 2 z 4 elewacji.
   - Liczba otworów bywa za duża: w kalateach 31 przy ok. 20 na elewacjach.
9. **Garaż.**
   - Brama jest w 5 z 5 domów z garażem, które ukończyły analizę.
   - Kalateach ma dwie bramy pojedyncze, a model jedną bramę i drugi otwór jako przeszklenie 2,5 m z parapetem 0.
   - Dach garażu: patrz punkt 6.
10. **Kominy i okna dachowe.**
    - Kominy: w robiniach 0 z 3, w dziewannie 2 z 2, w kalateach 1 z 2, w jalowcach 2 z 3–4.
    - Okna dachowe: w robiniach 2 z 2, w dziewannie 6 przy 5 widocznych, w kalateach 2 przy ok. 6.
11. **Ściany wewnętrzne** są we wszystkich modelach: 16–47 ścian, 8–14 drzwi wewnętrznych. Liczba pomieszczeń jest stale mniejsza od wykazu: 9–16 wobec 12–21 na stronie. Podobnie jest w zbiorze deweloperskim.
12. **Wydajność.**
    - Czas: dev 4:27–7:01 (mediana 5:53), holdout 3:23–8:39 (mediana 5:51).
    - Pamięć szczytowa: 967–1091 MiB.
    - Odczyt wymiarów (`metricExtractionMs`) zajmuje 83–89 % czasu, w tym etap `PLAN_COPY` 190–340 s.
    - Wycinki OCR: 576–1185 na dom.
    - Porażka nie jest tańsza od sukcesu. Stop zapada po pełnym odczycie OCR, po 5:20–8:39.

## Modułowość: co naprawdę powstaje

Tabela liczy ukończone modele: 9 dev i 7 holdout. W kolumnach jest liczba domów, w nawiasie liczba elementów. Źródłem jest `model.json`.

| Rodzaj modułu / elementu | Dev | Holdout | Uwagi |
|---|---|---|---|
| Okno `WINDOW_SASH` / `WINDOW_FIXED` | 9 (51) / 9 (24) | 7 (60) / 7 (24) | Każde okno ma moduł. Podział skrzydeł opis lokalny ustala rzadko (1–4 `SET_MODULE` na dom). |
| Drzwi `ENTRANCE_DOOR` | 7 (29) | 6 (26) | Nadużywane: patrz punkt 8. |
| Drzwi `BALCONY_DOOR` / `SLIDING_HS` | 7 (17) / 2 (3) | 3 (5) / 0 | HS tylko w Marcówkach i Bakopach. |
| Brama `GARAGE_SECTIONAL` | 6 (6) | 5 (5) | Brama podwójna to 1 szeroki moduł. Dwie bramy pojedyncze nie powstają. |
| Drzwi wewnętrzne `INTERIOR_DOOR` | 9 (83) | 7 (73) | |
| Otwór bez modułu | 0 | 1 dom (2) | galuszkach, dom zapieczętowany |
| Ściana zewnętrzna / wewnętrzna (oś, grubość, kondygnacja) | 9 (118) / 9 (169) | 7 (109) / 7 (168) | Ściany są parametryczne. Ściany kolankowe, wypełnienia szczytów i ściany lukarn nie powstają jako osobne panele. |
| Dach dwuspadowy z modułem `RAFTER_TILED` | 4 | 2 | |
| Dach kopertowy / przenikający z płaszczyzn (`ROOF` + `RAFTER_TILED`) | 3 / 1 | 4 / 0 | |
| Dach płaski ze źródła | 1 (Marcówki, z przekroju) | 0 | |
| **Dach płaski zastępczy `ASSUMED`, bez modułu** | 2 (3) | **7 (10)** | Element niemodułowy: „wysokość = wysokość kondygnacji”. |
| Dach na dwóch wysokościach | 3 | 6 | Prawie zawsze to dach główny plus zastępczy płaski. |
| **Lukarna (`DORMER`: GABLE / SHED / FLAT)** | **0** | **0** | Moduł istnieje, czytnik lokalny nic nie podał. Lukarn biodrowych i łukowych nie ma nawet w katalogu (`capabilities.ts`). |
| Komin | 7 (11) | 4 (6) | |
| Okno dachowe `ROOFLIGHT` | 6 (17) | 4 (12) | |
| Taras / balkon z balustradą | 5 (13) / 3 (4) | 5 (11) / 1 (2) | |
| Rama szczytowa (`GABLE_FRAME`) | 1 (Marcówki) | 0 | |
| Pas / belka (`linearSolid`) | 1 (Marcówki) | 0 | |
| Wykończenie elewacji (`surfaceRegion`) | 2 (4) | 1 (9) | |
| Schody wewnętrzne | 6 | 3 | |
| Zadaszenie, pergola, żaluzje lamelowe, podcień (zespoły `CANOPY`, `PERGOLA`, `ENTRANCE`) | 0 | 0 | Są w schemacie, lokalnie nie powstają. |

**Odpowiedź na pytanie OWNER-a:**

- Analizator nadal buduje dom z modułów: okien, drzwi, bram, ścian, dachów z płaszczyzn, kominów i okien dachowych.
- **Dachów różnopoziomowych nie składa z modułów.** Niższa część prawie zawsze dostaje zastępczy dach płaski.
- **Lukarn i „jaskółek” na ścieżce lokalnej nie ma wcale.**

## Czy OWNER rozpozna dom (tylko obejrzane, z modelem)

| Dom | Ocena | Trzy największe różnice |
|---|---|---|
| robiniach | częściowo | Brak dwóch „jaskółek” i lukarny bocznej. Brak 3 kominów. Brak portyku z kolumnami przed wejściem, a w miejscu tylnej części pod dachem jest płaska nakładka. |
| dziewannie | nie | Piwnica pod ziemią, a parter z poddaszem zlane w ścianę wysoką na ok. 11 m. Garaż jako wysoka skrzynka z płaskim dachem zamiast dachu 24°. Brak naczółków, lukarny od ogrodu i balkonu szczytowego. |
| kalateach | nie | Poddasze jako płaska skrzynka wystająca z dachu kopertowego. Skrzydło garażu z płaskim dachem zamiast niższego dachu kopertowego, przy 16 % brakującej powierzchni. Brak dwóch „jaskółek” i drugiej bramy. |
| jalowcach | częściowo (najbliżej) | Brak drzwi wejściowych we wnęce i zadaszenia tarasu z lamelami. Tylne przeszklenia do podłogi zamienione na okna z parapetem. Mniej kominów. |

Bursztynkach i diaskiach nie mają modelu. Domów zapieczętowanych nie oceniałem wizualnie, żeby nie studiować ich błędów.

## Zalecana kolejność poprawek (wpływ × liczba domów)

1. **Odczyt rzutu przed rekonstrukcją: skala i ściany (5 z 12 domów bez modelu).**
   - Rozstrzyganie skali, gdy niezależne odczyty zgodnie przeczą głosowi strony.
   - Ściany rysowane konturem z czarnymi filarami.
   - Domknięcie obrysu przy dużych przeszkleniach.

   Od tego zależy wszystko dalej. Do tego potrzebny jest wczesny stop: dziś porażka zapada dopiero po 5–9 minutach OCR.
2. **Dach złożony zamiast płaskiego zastępstwa (7 z 7 ukończonych).**
   - Niższa część ma dostawać dach spadzisty z drugim kątem ze strony, z rzutu i z elewacji.
   - Gdy kąta brakuje, ma być pytanie do użytkownika, a nie płaski dach.
3. **Piwnica w łańcuchu kondygnacji (3 z 12 mają piwnicę: dziewannie z zepsutym łańcuchem, dabrowkach z parterem na ±0, andromedach zatrzymany wcześniej na skali).** Parter musi stać na ±0, nawet gdy pakiet ma rzut piwnicy.
4. **Lukarny i „jaskółki” (co najmniej 6 z 12 domów je ma, 0 zbudowanych).**
   - Czytnik odmawia, bo jego założenie o „jednolitym pasie dachu” nie działa właśnie tam, gdzie lukarna jest.
   - Lukarna ma też ślad na rzucie poddasza: ścianę czołową i okna w linii elewacji.
5. **Wejście i rodzaj drzwi (3 z 4 obejrzanych bez wejścia, 6 z 7 z nadmiarem `ENTRANCE_DOOR`).** Wejście trzeba szukać we wnęce i w podcieniu, a drzwi tarasowe i balkonowe nazywać po ich roli.
6. **Elewacje boczne bez strony (dotyczy części domów obu zbiorów).** Przypisanie lewa/prawa z obwiedni i rzutu dałoby czytnikom wysokości i lukarn dwie dodatkowe elewacje.
7. **Kominy i okna dachowe:** braki w 2 z 4 obejrzanych.
8. **Czas:** wcześniejsze zakończenie przy porażce i mniej powtórnych odczytów w `PLAN_COPY`.

Każdą poprawkę trzeba sprawdzić na domach zapieczętowanych dopiero po zamrożeniu kodu. Domy do obejrzenia mają już ślady tej analizy.

## Czego nie sprawdzono

- **Telefonu.** Wszystkie czasy pochodzą z serwera Linux x64 współdzielonego z innym zadaniem. Telefonu nie mierzyłem.
- **Przyczyn błędów w 6 domach zapieczętowanych.** Celowo, zgodnie z podziałem. Ich modeli też nie oglądałem.
- **Lukarny „wole oko” (łukowej).** Nie było jej w zbiorze.
- **Położenia i szerokości poszczególnych otworów na rysunkach.** Porównywałem liczbę, rodzaj i stronę, a nie każdy wymiar.
- **Kąta dachu odczytanego z rysunku.** Model przepisuje kąt z opisu strony.
- **Podglądów 3D domów deweloperskich** (poza próbą narzędzia na Marcówkach) ani zgodności z dostarczonymi modelami.
- **Trybu bez opisu lokalnego (`DESCRIBE=OFF`).** Wszystkie analizy szły z opisem, jak na telefonie.
- **Wariantu domów deweloperskich z innej pamięci podręcznej.** Każdy dom uruchomiłem raz, bez powtórzeń.
