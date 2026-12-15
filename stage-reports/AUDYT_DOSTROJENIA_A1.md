# A1 • Czy lokalny analizator jest „dostrojony pod Marcówki”?

15 grudnia 2026 · gałąź `a1-overfit-audit` od `main` 90a4fbae · etap wyłącznie diagnostyczny: zachowanie analizatora
nie zostało zmienione. W repozytorium przybył tylko ten raport i skrypt badawczy `research/a1-overfit/ablate-run.ts`
(sam odczyt i powtórka, bez zapisu do repozytorium, bez płatnych wywołań).

## Najkrótsza odpowiedź

1. **Nie ma twardego kodowania Marcówek w kodzie, który działa na telefonie.** Kod nie zawiera nazwy, adresu, numeru
   projektu, oczekiwanej powierzchni ani wymiaru Marcówek. Nie wczytuje też modelu wzorcowego. Pilnują tego testy
   architektury. Szczegóły w części 2.
2. **Marcówki przechodzą z innych powodów.** Na nich zbudowano pierwsze wersje analizatora (wrzesień 2026), więc
   wiele ogólnych reguł ma kształt tego domu. Dwa przykłady zostały zmierzone. Pierwszy to okno grubości pasm
   ścian (0,45–1,9), wpisane w pierwszy commit analizatora. Przesunięte o ±20 % zmienia Marcówki tylko w jednym
   kierunku z czterech, a Lucerna dostaje w każdym kierunku **odmowę**. Drugi to rama szczytowa. Analizator szuka
   jej tylko przy szczycie od frontu, a Marcówki są jedynym z dziewięciu domów z takim dachem i jedynym, który ramę
   dostaje. Marcówki nie korzystają z liczb ze strony katalogu: bez powierzchni, wysokości i tabeli pomieszczeń
   ich bryła się nie zmienia. To samo dotyczy Bakop, Klematisów, Narcyzów i Zefirantów.
3. **To, co aplikacja pokazuje jako „Dom w marcówkach”, nie jest dzisiejszym wynikiem analizatora.** Jest to
   zamrożony wynik z listopada (analizator plus odczyty API i szkice OWNER-a), poprawiony ręcznym audytem 1:1
   i obserwacjami wpisanymi przez asystenta. Szczegóły w części 3.
4. **Trzy z dziewięciu domów „przechodzą” tylko dzięki liczbie z katalogu.** Lucerna, Rukola i Jabłonki wychodzą
   poprawnie dzięki odczytom ratunkowym dodanym 14.12 właśnie dla nich. Te odczyty przyjmują wynik tylko wtedy, gdy
   zgadza się z powierzchnią zabudowy podaną na stronie (±8 % / ±6 %). Bez tej liczby Lucerna ma 8 m² zamiast 95,
   Rukola 58 zamiast 108, a Jabłonki tracą piętro. Zgodność powierzchni nie świadczy więc o poprawności tych
   domów, bo ta sama liczba wybrała wynik. Werbena, Lucerna i Rukola bez wysokości budynku ze strony tracą cały dach.
5. **Najbardziej dostrojone elementy**, w kolejności: odczyty ratunkowe z 14.12 (pod Lucernę, Rukolę i Jabłonki),
   okno grubości pasm ścian i udział ścian w bryle (z okresu Marcówek), rama szczytowa (Marcówki), progi otworów
   i bram, reguły EXTERIOR-COMPLETE (Bakopy). Ranking z dowodami jest w części 4. Wiele innych stałych przy
   ±20–30 % nie zmienia niczego.
6. **Na nowych domach jest dużo gorzej.** Z 6 losowo wybranych projektów ARCHON, na których nikt nie pracował,
   model powstał w 2, a 4 skończyły się odmową. Jeden z dwóch modeli ma skalę wziętą z powierzchni ze strony
   i nie ma drzwi zewnętrznych. Na 9 domach rozwojowych model powstaje w 9.

Co zmierzono, a co wynika tylko z czytania kodu, jest zaznaczone przy każdej tezie: **[pomiar]** albo **[kod]**.

## 1. Jak sprawdzano

- **Ta sama ścieżka co telefon.** `runAnalysis` wywołano jak w `apps/local-analyzer/src/local.ts:104-106`
  (`localDescribe: 'ON'`, `preferOriginalSheets: true`). Użyto tego samego OCR, tego samego klasyfikatora obrazów
  i lokalnych kopii bajtów dziewięciu domów z `research/source-to-model/l1/houses.tsv`, bez sieci. Kod uruchamiano
  z czystej kopii HEAD 90a4fbae w katalogu tymczasowym, z własnymi dowiązaniami pakietów `@buildapp`, a nie
  z kopii roboczej innej sesji.
- **Zrzut i powtórka.** Pełny bieg zajmuje 3–8 min na dom. Zapisano z niego pakiet źródeł, graf obserwacji i odczyty
  wymiarów (`--mode dump`). Kolejne biegi podają je z powrotem (`--mode replay`, `reuseMetrics`). Odczyt rysunków
  i OCR nie jest powtarzany. Rekonstrukcja, opis L1, reguły dostawy i weryfikacja liczą się od nowa w 10–25 s.
  Powtórka bez zmian dała **ten sam skrót modelu we wszystkich 9 domach**, więc powtórka jest wierna.
- **Ograniczenie metody.** Powtórka sprawdza tylko stałe działające po odczycie wymiarów: segmentację rzutu,
  rozwiązanie bryły, otwory, dach, kominy, opis L1. Progi OCR, wielkość arkusza i odczyt skali z łańcuchów
  wymiarowych działają wcześniej. Tu je oceniono z kodu i historii, bez perturbacji.
- **Perturbacje.** Sprawdzono 46 wariantów: 41 zmian w kodzie i 5 usunięć liczb ze strony. Każdy wariant to kopia drzewa z jedną zmianą. Zwykle
  wartość przesunięto o ±20–30 % albo wyłączono całą gałąź. Osobno usuwano liczby ze strony katalogu: powierzchnię
  zabudowy, wysokość, powierzchnię garażu i tabelę pomieszczeń. W każdym domu mierzono to samo: czy powstał model,
  powierzchnię zabudowy względem katalogu, liczbę kondygnacji, dachy, otwory według rodzin, bramy, kominy, okna
  dachowe, ramy szczytowe i moduły stolarki.
- **Historia.** Dla 635 nazwanych stałych liczbowych z `reconstruction`, `source-metrics`, `source-analyzer`,
  `source-cv` i `analysis-service` ustalono commit, który je wprowadził (`git log -S`). Sprawdzono też, czy commit
  i raport etapu wskazują konkretny dom.

### Stan wyjściowy (HEAD 90a4fbae, ścieżka telefonu, te same bajty) [pomiar]

Moduły to typy stolarki, które dobrał etap L1 i reguły dostawy.

| dom | wynik | zabudowa m² (katalog) | kondygnacje | dachy | okna/drzwi wg rodzin | bramy | kominy | okna dach. | ramy szczytowe | moduły |
|---|---|---|---|---|---|---|---|---|---|---|
| Marcówki | model | 130.7 (131.16) -0.3% | 2 | FLAT×1, GABLE×1 | GARAGE_DOOR×1, GLAZED_DOOR×2, MULTI_PANEL_GLAZING×5, WINDOW×3 | 1 | 2 | 3 | 2 | BALCONY_DOOR×2, ENTRANCE_DOOR×3, GARAGE_SECTIONAL×1, INTERIOR_DOOR×10, ROOFLIGHT×3, SLIDING_HS×2, WINDOW_FIXED×3, WINDOW_SASH×1 |
| Bakopy | model | 226.5 (227.89) -0.6% | 1 | — + 5 połaci | DOOR×1, GARAGE_DOOR×1, GLAZED_DOOR×2, MULTI_PANEL_GLAZING×2, WINDOW×7 | 1 | 0 | 0 | 0 | BALCONY_DOOR×1, ENTRANCE_DOOR×9, GARAGE_SECTIONAL×1, INTERIOR_DOOR×10, SLIDING_HS×1, WINDOW_FIXED×2, WINDOW_SASH×5 |
| Lucerna | model | 95.2 (97.92) -2.8% | 2 | GABLE×1 | GARAGE_DOOR×1, GLAZED_DOOR×2, MULTI_PANEL_GLAZING×1, WINDOW×8 | 1 | 2 | 1 | 0 | ENTRANCE_DOOR×2, GARAGE_SECTIONAL×1, INTERIOR_DOOR×5, ROOFLIGHT×1, WINDOW_FIXED×2, WINDOW_SASH×7 |
| Rukola | model | 108.4 (114.51) -5.3% | 2 | FLAT×2 + 4 połaci | DOOR×3, GARAGE_DOOR×1, MULTI_PANEL_GLAZING×1, WINDOW×11 | 1 | 1 | 5 | 0 | BALCONY_DOOR×1, ENTRANCE_DOOR×5, GARAGE_SECTIONAL×1, INTERIOR_DOOR×10, ROOFLIGHT×5, WINDOW_FIXED×3, WINDOW_SASH×8 |
| Werbena | model | 115.3 (115.08) +0.2% | 2 | FLAT×1 + 4 połaci | GARAGE_DOOR×1, GLAZED_DOOR×1, MULTI_PANEL_GLAZING×1, WINDOW×11 | 1 | 1 | 3 | 0 | BALCONY_DOOR×3, ENTRANCE_DOOR×3, GARAGE_SECTIONAL×1, INTERIOR_DOOR×10, ROOFLIGHT×3, WINDOW_FIXED×2, WINDOW_SASH×7 |
| Jabłonki | model | 104.5 (104.81) -0.3% | 2 | GABLE×1 | GARAGE_DOOR×1, MULTI_PANEL_GLAZING×3, WINDOW×10 | 1 | 1 | 1 | 0 | BALCONY_DOOR×3, GARAGE_SECTIONAL×1, INTERIOR_DOOR×8, ROOFLIGHT×1, WINDOW_FIXED×4, WINDOW_SASH×6 |
| Klematisy 2 v3 | model | 79.0 (90.52) -12.7% | 2 | — | GLAZED_DOOR×2, WINDOW×11 | 0 | 0 | 0 | 0 | ENTRANCE_DOOR×2, INTERIOR_DOOR×9, WINDOW_FIXED×1, WINDOW_SASH×10 |
| Narcyzy 14 B | model | 85.3 (91.68) -6.9% | 2 | GABLE×1 | MULTI_PANEL_GLAZING×2, WINDOW×6 | 0 | 2 | 0 | 0 | BALCONY_DOOR×4, INTERIOR_DOOR×10, WINDOW_FIXED×2, WINDOW_SASH×2 |
| Zefiranty 3 | model | 129.7 (138.25) -6.2% | 2 | — + 4 połaci | DOOR×2, GLAZED_DOOR×1, MULTI_PANEL_GLAZING×2, WINDOW×12 | 0 | 2 | 4 | 0 | BALCONY_DOOR×3, ENTRANCE_DOOR×5, INTERIOR_DOOR×11, ROOFLIGHT×4, WINDOW_FIXED×5, WINDOW_SASH×5 |

Różnice względem `AUDYT_ANALIZATORA_V11.md`: tam Klematisy, Narcyzy i Zefiranty nie były w tabeli. Tu mają odpowiednio
−12,7 %, −6,9 % i −6,2 % powierzchni. Klematisy nadal nie mają dachu.

### Kontrola: 6 domów spoza zestawu [pomiar]

Żeby sprawdzić, jak analizator radzi sobie z domami, na których go nie stroiono, wybrano 6 projektów
z `holdout/pool.txt`. Wybór był deterministyczny: ziarno `SHA-256("A1-OVERFIT-CONTROL-90a4fbae")`, tylko rodziny,
które nie występują w żadnym raporcie etapu, w `PROJECT_STATUS.md`, w listach wykluczeń ani w zestawach z
`research/source-to-model`. Żadna strona nie była wcześniej otwierana. Każdy dom przeszedł tę samą ścieżkę
telefonu, z pobraniem przez sieć do katalogu tymczasowego. Kodu na tych domach nie zmieniano.

| dom | wynik | zabudowa m² (katalog) | kondygnacje | dachy | okna/drzwi wg rodzin | bramy | kominy | okna dach. | ramy szczytowe | moduły |
|---|---|---|---|---|---|---|---|---|---|---|
| [Dom w głogu ver. 2](https://www.archon.pl/projekty-domow/projekt-dom-w-glogu-ver-2-madc211434a156) | ODMOWA METRIC_RESOLUTION_INCONCLUSIVE | | | | | | | | | |
| [Dom w agreście 2](https://www.archon.pl/projekty-domow/projekt-dom-w-agrescie-2-m8e326993b11c5) | ODMOWA METRIC_RESOLUTION_INCONCLUSIVE | | | | | | | | | |
| [Dom w perłowce BN](https://www.archon.pl/projekty-domow/projekt-dom-w-perlowce-bn-m5dd21844cde8e) | ODMOWA METRIC_RESOLUTION_INCONCLUSIVE | | | | | | | | | |
| [Dom w piórkówkach](https://www.archon.pl/projekty-domow/projekt-dom-w-piorkowkach-mc2f27873aa76c) | model | 80.2 (80.16) -0.0% | 1 | FLAT×1, GABLE×1 | WINDOW×11 | 0 | 0 | 0 | 0 | INTERIOR_DOOR×3, WINDOW_FIXED×5, WINDOW_SASH×4 |
| [Dom w jeżynach 2 (PD) ver. 2](https://www.archon.pl/projekty-domow/projekt-dom-w-jezynach-2-pd-ver-2-m88c2465d2aa21) | model | 101.3 (104.29) -2.8% | 2 | GABLE×1 | DOOR×1, WINDOW×9 | 0 | 1 | 4 | 0 | ENTRANCE_DOOR×1, INTERIOR_DOOR×8, ROOFLIGHT×4, WINDOW_FIXED×1, WINDOW_SASH×8 |
| [Dom w aromach 5 (G2E OZE)](https://www.archon.pl/projekty-domow/projekt-dom-w-aromach-5-g2e-oze-m9e22797a2148a) | ODMOWA PLAN_RESOLUTION_INCONCLUSIVE | | | | | | | | | |

- **4 z 6 domów dostały odmowę.** Trzy nie ustaliły skali rzutu (`METRIC_RESOLUTION_INCONCLUSIVE`), jeden
  odczytał parter jako 45,8 m² zamiast 143,3 m² (`PLAN_RESOLUTION_INCONCLUSIVE`). OCR działał tak samo jak w domach
  rozwojowych: 264–335 odczytów na dom, a w Marcówkach 268.
- **Piórkówki**: skala pochodzi z powierzchni zabudowy ze strony (`PUBLISHED_FOOTPRINT_SCALE`), więc różnica 0,0 %
  powstaje z konstrukcji wyniku, a nie z pomiaru. Model jest `PARTIAL` i nie ma żadnych drzwi zewnętrznych:
  wszystkie 11 otworów to okna. To drugi dom z dachem dwuspadowym ze szczytem od frontu (`GABLE:Z`). Rama
  szczytowa nie powstała, więc fałszywej ramy tu nie było.
- **Jeżyny**: jedyny czysty wynik. Skala zmierzona (`STRONG`), −2,8 % względem katalogu, 2 kondygnacje, dach
  dwuspadowy 35°, 1 komin, 4 okna dachowe.

Na 9 domach rozwojowych model powstaje w 9 przypadkach, a na 6 nowych w 2, z czego jeden opiera się na liczbie
z katalogu. To najmocniejszy pomiar w tym audycie. Próba jest mała, ale różnica jest zbyt duża, żeby uznać ją
za przypadek.

## 2. Bezpośrednie wycieki tożsamości domu [kod]

| Gdzie | Co | Czy może zmienić wynik |
|---|---|---|
| Kod wykonawczy (`packages/{source-*,reconstruction,analysis-service,geometry,model,mobile-scene}/src`, `apps/local-analyzer/src`) | Brak nazw, adresów, kodów projektów i numerów katalogowych domów. Brak importu `reference-marcowki`, `candidates`, fikstur i ewaluacji. Sprawdzono też liczby z katalogu (131,16; 227,89; 97,92; 114,51; 104,81; 115,08; 38,01; 0,608 i inne): żadna nie jest w kodzie. | Nie |
| Komentarze w kodzie wykonawczym | „Bakopy” w 26 wierszach (np. `reconstruct-v2.ts:2071`: „the living wing 40.58 m² and the garage 32.8 m² against 38.01 m²”, `plan-decomposition.ts:365,3348,3434,3459,3540,3733`, `opening-reading.ts:333`, `elevation-background.ts:2`), „Zefiranty” w 9, „Lipienniki”/„Arlety” po 1 (`source-metrics/src/extract.ts:990`). Marcówek nie ma: nazwa i 11 wymiarów są zakazane testem. | Nie. To ślad, dla którego domu powstała reguła. |
| Testy architektury | `tests/architecture/analyzer.test.ts:72-114` zakazuje nazwy, identyfikatora i 11 wymiarów Marcówek, ale **tylko w 6 pakietach `source-*`** (wiersz 62). `reconstruction.test.ts:75,207` i `analyzer-v2.test.ts:167` robią to samo dla `reconstruction`. `assemblies.test.ts`/`second-house.test.ts` dodają Rarytasy. **Dla Bakop, Zefirantów i domów L1/V11 nie ma żadnej blokady liczb.** | Brak blokady to luka. Wycieku dziś nie ma. |
| `packages/reconstruction/package.json:25` | `@buildapp/reference-marcowki` jest zależnością pakietu wykonawczego. Używają go tylko `scripts/` (`marcowki.ts`, `no-reference.ts`). `src/` go nie importuje. | Nie |
| `apps/local-analyzer/src/self-test.ts:27` | Importuje `@buildapp/synthetic-drawings/ocr-corpus`. To syntetyczne etykiety do autotestu OCR, nie dom. | Nie |
| `source-analyzer/src/content-head.json` | Klasyfikator roli obrazu: „818 DEV images of 27 house families (… the eight regression houses included, the ten TEST houses excluded by family)”. Został dopasowany na domach rozwojowych. Ma tylko prawo weta, czyli odebrania obrazu czytnikowi. | Pośrednio. Kategoria (b). |
| Aplikacja Android (`apps/android/app/src/main`) | Nazwa Marcówek występuje tylko jako tytuł gotowej sceny i w komentarzach `MARCOWKI-UI`. Wklejony link nie jest nigdzie mapowany na gotową scenę: każdy link uruchamia analizator, a wynik trafia do osobnego domu. | Nie |

Wniosek: **twardego kodowania nie ma**. Dostrojenie jest pośrednie: w progach, w gałęziach, które obsługują tylko
pewne układy, i w odczytach ratunkowych dopuszczanych przez liczbę z katalogu.

## 3. Co aplikacja pokazuje jako Marcówki [kod]

Telefon dostaje sześć gotowych scen: każdą pozycję `scenes.ts` z polem `showcase`
(`apps/android/app/build.gradle.kts:439`, `apps/android/app/scenes/index.json`). Marcówki to
`marcowki-c-v35501` (`packages/mobile-scene/scripts/scenes.ts:973`). Jej rodowód:

1. `sealedOwnerModel('marcowki-c-v35423', …)` (`scenes.ts:964`, budowa `scenes.ts:987-989`) to zamrożony model
   z `packages/candidates/src/owner-v35423/`.
2. v35423 = v35422 + dwa przesuwne drzwi tarasowe (`research/source-to-model/marcowki-audit/derive-v35423.ts`).
   v35422 = **ręczny audyt 1:1** na modelu v35414 (`derive-v35422.ts:20` `BASE_SHA`, wiersze 45+): pokrycie
   na ramach szczytowych, barwy zmierzone na elewacjach, drzwi wejściowe z doświetlem, taras drewniany.
3. v35414 = model **oddany w listopadzie**, kiedy analizator działał z API (`scenes.ts:796`). Geometria lokalna
   z v3.54.11, wykończenia ze szkiców OWNER-a i z odczytu elewacji przez API.
4. Na koniec `applyObservations` (`packages/mobile-scene/scripts/observations-v3553.ts`) przepuszcza przez
   wykonawcę korekt 7 propozycji `SET_MODULE`/`SET_LINING`. Wpisał je asystent z dwóch wizualizacji ARCHON.
   Potem idą reguły dostawy.

Model wzorcowy odrysowany ręcznie (`reference-marcowki`, scena `marcowki`, `scenes.ts:913`) **nie trafia do APK**.
Pokazywana scena nie jest jednak także dzisiejszym wynikiem analizatora. To jego zamrożony wynik z listopada
z dwiema warstwami ręcznych poprawek. Według etapu L1 (8.12) lokalny bieg na Marcówkach daje tę samą bryłę i różni się tylko wykończeniami
(`stage-reports/artifacts/v3650/STAGE_L1.md:33`). Skróty modeli nie są jednak identyczne. Pozostałe pięć scen (Bakopy, Lucerna, Rukola, Werbena, Jabłonki) to biegi przez **API** z nagranymi
odpowiedziami czytnika (H5/H7), a nie wyniki ścieżki lokalnej.

**Czy wynik analizatora jest gdzieś porównywany z wzorcem, zastępowany nim albo do niego poprawiany?** W kodzie
wykonawczym nie. `chooseDelivered` (`analysis-service/src/consult/choose.ts:26`, wołane w `run.ts:658`), arbitraż
brył (`consult/body-arbitration.ts`) i `roofFeatures` (`run.ts:653`) działają tylko, gdy wywołuje je pętla
konsultacji API. `local.ts` nie podaje żadnej z tych opcji. Wzorzec Marcówek czytają tylko testy wzorca
(`tests/benchmark/structural.test.ts`) na zamrożonych kandydatach. Analizator nie ma do niego dostępu.

## 4. Ranking elementów najbardziej dostrojonych

Kategorie: **(a)** pod jeden dom, **(b)** pod zestaw domów rozwojowych albo pod jednego wydawcę, **(c)** ogólna
reguła z uzasadnieniem fizycznym. „Zmienione domy” to liczba domów z 9, w których perturbacja zmieniła wynik.

| # | Element (plik:wiersz) | Skąd się wziął (commit, raport) | Co pokazała perturbacja [pomiar] | Kat. |
|---|---|---|---|---|
| 1 | **Odczyty ratunkowe z 14.12**: `recoverFragmentedPlan` (`reconstruction/src/v2/fragmented-walls.ts:92-128`) i `recoverAmbiguousStorey` (`:142-178`). Uruchamiają się, gdy parter ma < 80 % powierzchni z katalogu (`:97`). Wynik jest przyjmowany, gdy mieści się w ±8 % (`:123`) albo ±6 % (`:174`) powierzchni z katalogu. | 92da9155 (2026-12-14), `AUDYT_ANALIZATORA_V11.md`: „W Lucernie…”, „W Jabłonkach pierwotna skala… 0,608”. Powstały razem z tymi domami. | Wyłączenie pierwszego: Lucerna i Rukola dostają **ODMOWĘ**, pozostałe 7 domów bez zmian. Wyłączenie drugiego: Jabłonki tracą piętro (2→1), bramę i 4 okna, reszta bez zmian. Próg ±8 % → ±5 %: Rukola dostaje **ODMOWĘ**, bo jej wynik to −5,3 %. Bez powierzchni z katalogu ta sama trójka się rozsypuje: Lucerna 95→8 m², Rukola 108→58 m², Jabłonki 1 kondygnacja. | **(b)** trzy domy; każda gałąź zadziałała tylko na 1–2 z nich |
| 2 | **Okno grubości pasm ścian**: `WALL_WINDOW_MIN_SHARE = 0.45` i `WALL_WINDOW_MAX_SHARE = 1.9` (`reconstruction/src/layout.ts:775-777`). Druga runda szukania ścian bierze tylko pasma od 0,45 do 1,9 grubości typowej ściany. | Liczby są już w pierwszym commicie analizatora 4505e148 (2026-09-16, okres, gdy jedynym domem były Marcówki: `layout.ts:206-207` tamtej wersji). Nazwane w 39171492, poszerzone dla A01 w eb69b0ed. | ±20 % w czterech kierunkach zmienia 5–9 domów na 9. **Lucerna dostaje ODMOWĘ we wszystkich czterech.** Jabłonki we wszystkich czterech tracą bramę i otwory (wraca 94 m²). Dach złożony Bakop rozpada się w trzech z czterech. **Marcówki zmieniają się tylko w jednym kierunku** (0,35: 131→137 m², drugi dach płaski). Narcyzy i Werbena zmieniają się po razie. | **(a)** pochodzi z Marcówek. Najmocniej zmierzone dostrojenie. |
| 3 | **Rama szczytowa i pas pod okapem** czytane tylko przy kalenicy w osi Z, czyli przy szczycie od frontu i od tyłu (`reconstruction/src/v2/reconstruct-v2.ts:2806`). Pas musi mieć jasny ton ściany 0,25–1,5 m pod krawędzią dachu (`v2/facade.ts:80-101`). | Od Analyzer v2 59d56761 (2026-09-24, kandydat „marcowki-auto-v2”). Symetrycznej gałęzi dla szczytów bocznych (kalenica X) nie ma. | Z 9 domów tylko Marcówki mają dach dwuspadowy z kalenicą Z (`GABLE:Z`). Lucerna, Jabłonki i Narcyzy mają `GABLE:X`. Ramy szczytowe dostały **tylko Marcówki (2)**, w pozostałych 8 domach jest 0, a gałąź nie jest tam nawet wykonywana. | **(a)** Marcówki |
| 4 | **Minimalny udział ścian w bryle** `MIN_MASS_WALL_FRACTION = 0.35` (`layout.ts:630`) i najmniejsza komórka `DEFAULT_MIN_CELL_M = 0.45` (`plan-decomposition.ts:461`). | 0,35 jest w pierwszym commicie 4505e148, 0,45 m pochodzi z 49dae304 (N7-FIX-04). | 0,35→0,42: Lucerna traci piętro, dach i kominy, a dach Bakop rozpada się. 0,45→0,35: zmiana w 4 domach, w tym znów dach Bakop. Marcówki bez zmian w bryle. | **(b)** |
| 5 | **Progi rodzin otworów**: brama od `VEHICLE_DOOR_MIN_WIDTH_M = 2.2`, okno wielodzielne od `MULTI_PANEL_MIN_WIDTH_M = 2.0`, drzwi do `DOOR_MAX_WIDTH_M = 1.3` (`reconstruction/src/v2/opening-reading.ts:244-310`). | Wartości z Analyzer v2 (59d56761, 7e018286, kandydat Marcówek), nazwane w refaktorze d789e7ad. Reguła „brama w ścianie garażu w każdej bryle” (d62268bc, v3.45) w komentarzu `:336-337` opisuje bramę 2,75 m w ścianie bryły głównej, czyli bramę Marcówek. | 2,2→2,6 m: znikają bramy Lucerny (2,40), Werbeny (2,40) i Jabłonek (2,51, choć rysunek podaje 2,75). Bramy Marcówek (2,75), Rukoli (2,80) i Bakop (5,02) zostają. Próg okna wielodzielnego 2,0→2,4 zmienia 2 z 5 przeszkleń Marcówek. Próg drzwi 1,3→1,5 zmienia Werbenę, Klematisy i Zefiranty. W drugą stronę (1,8 m; 1,1 m; 1,6 m) zmiany są małe. | **(b)/(c)**: wartości fizycznie sensowne, ale trzy z sześciu bram leżą tuż nad progiem |
| 6 | **Reguły EXTERIOR-COMPLETE dla Bakop**: drzewa za dachem jako tło (`v2/elevation-background.ts`, 19 stałych) i dopasowanie garażu do powierzchni garażu ze strony `GARAGE_BODY_AREA_TOLERANCE = 0.1` (`v2/reconstruct-v2.ts:519, 2036-2076`). | 601a48b0 (2026-11-04, „E9, Bakopy”). Komentarz `reconstruct-v2.ts:2071` podaje liczby Bakop. | Bez tła z drzew zmieniają się **tylko Bakopy**: dach złożony z 5 połaci zamienia się w płaski i dwuspadowy. Tolerancja 0,1→0,07 zmienia **tylko Bakopy**: z 1 bramy robią się 3, bo oba przeszklenia tarasowe stają się bramami. | **(a)** Bakopy |
| 7 | **Dach wymaga wysokości budynku ze strony**: `approximateRidge` (`v2/roof-datum.ts:95-125`), gdy przekrój nie podaje kalenicy. | c4618749 (005T-N3), rozszerzone w EXTERIOR-COMPLETE (Zefiranty) i v3.51. | Bez `building_height` Lucerna, Rukola i Werbena tracą cały dach, a z nim kominy i okna dachowe. Marcówki mają kalenicę w przekroju i się nie zmieniają. | **(c)** jako sprawdzenie, ale u 3 z 9 domów dach istnieje tylko dzięki liczbie ze strony |
| 8 | **Kominy**: blok widoczny na każdej kondygnacji (tolerancja 0,35 m) albo ciemna kolumna ≥ 0,4 m nad dachem na renderze (`v2/roof-details.ts:529-575`, warunek `:564`). | Analyzer v2 59d56761 (Marcówki). | Tolerancja 0,35→0,25: Rukola traci komin. Bez renderów zmienia się tylko skrót modelu Marcówek. Kominy zostają, a różnicy w śledzonych wielkościach nie ma. Próg 0,3 m nic nie zmienia. Słaby dowód dostrojenia. Reguła z założenia faworyzuje domy piętrowe z murowanymi kominami na obu rzutach. | **(b)/(c)** |
| 9 | **Kalibracja rzutu w pikselach**: arkusz ≤ 853 px, typowa ściana 7–27 px (`source-cv/src/reading-size.ts:42-54`), pasma 5–40 px (`source-cv/src/bands.ts:65`, `layout.ts:621`). | 101f9d72/cda05903 (ANY-LINK-3/4): „the corpus's plans are served at up to 853 px”. | Nie perturbowano, bo działa przed odczytem wymiarów. Z kodu: progi opisują rysunki ARCHON zestawu rozwojowego. | **(b)** wydawca i korpus |
| 10 | **Podział szyb L1**: `minPaneShare = 0.21` (`analysis-service/src/describe/window-panes.ts:43`) i czytnik lukarn `DORMER` (`describe/dormers.ts`). | eab16f20 i dalsze (L1, 2026-12-08). Raport L1 sam pisze, że 21 % opiera się na 4 niezgodnościach z 3 domów. | 0,16 i 0,26 nic nie zmieniają. Opis L1 zatwierdził podział tylko w 4 z 9 domów (Marcówki 4 wpisy, Werbena 2, Bakopy 1, Narcyzy 1). Czytnik lukarn nazwał jedną lukarnę w Bakopach, które lukarny nie mają. | **(b)**, wpływ mały |
| – | Bez efektu przy ±20–30 % na tych 9 domach: przedziały powierzchni w wyborze odczytu 0,06/0,2 (`plan-resolution.ts:404`, `layout-gate.ts:162-163`), `CHAIN_REACH_M` (Zefiranty, `v2/thin-body.ts:214`), `GATE_BAY_*` (Bakopy, `plan-decomposition.ts:359-372`), `CONVENTION_WALL_M`, `PLAUSIBLE_WALL_M`, `STOREY_WALL_SHARE` (prawie), `EAVES_OPEN_MIN_M`, powierzchnia garażu ze strony | różne | 0 domów zmienionych | brak dowodu dostrojenia |

Inwentarz stałych **[kod, historia]**. W pięciu pakietach rdzenia jest 635 nazwanych stałych liczbowych
(bez `single-image`). 213 z nich wprowadziły commity, które w treści nazywają konkretny dom: Rarytasy 113,
Marcówki 96, A01 74, Sasanki 56, Cieszynianki 56, Arganiach 47, Goździkowce 41, Trytomach 39, Bakopy 31,
Zefiranty 6, Ballina 6. Jeden commit może nazywać kilka domów. 422 stałe powstały w commitach bez nazwy domu.
Zmiana wartości już nazwanej stałej zdarza się rzadko: według `git log -G` tylko 4 stałe mają
więcej niż jeden commit zmieniający definicję. Dostrajanie polegało więc głównie na **dopisywaniu nowych reguł i gałęzi pod kolejny dom**, a nie na
przesuwaniu progów. Domy rozwojowe nie ograniczają się do dziewięciu z `houses.tsv`. W historii pracowało się też
na Rarytasach, Kosaćcach, Cieszyniankach, Goździkowcach, A01, Sasankach, Arganiach, Trytomach, Ballinie,
Jarzmiankach i Zefirantach G2.

### Co oznaczają najważniejsze pozycje

**Odczyty ratunkowe są dopasowane do liczby z katalogu, nie do rysunku.** Lucerna, Rukola i Jabłonki w raporcie
V11 mają −2,8 %, −5,3 % i −0,3 % różnicy powierzchni. Ta zgodność nie jest jednak niezależnym potwierdzeniem.
Odczyt ratunkowy uruchamia się, gdy pierwszy wynik jest za mały względem katalogu (`fragmented-walls.ts:97`).
Zostaje przyjęty tylko wtedy, gdy trafi w katalog z dokładnością 8 % (`:123`) albo 6 % (`:174`). Odczyt piętra
musi przy tym być bliżej katalogu niż poprzedni (`:176`). Liczba ze strony najpierw wybiera wynik, a potem nie może
go już sprawdzić. Ten sam błąd projektowy opisuje `published-scale.ts` („the published figure is spent”), ale tutaj
liczba nie zostaje oznaczona jako zużyta. Wynik Rukoli przechodzi tylko dlatego, że tolerancja wynosi 8 %, a nie 5 %.
Bez liczby z katalogu analizator oddaje Rukolę jako bryłę o połowie powierzchni ze statusem
`COMPLETE_WITH_OPEN_QUESTIONS` i skalą `STRONG`, a Lucernę jako 8 m² `PARTIAL` **[pomiar]**. Na stronie bez
podanej powierzchni zabudowy, czyli u innego wydawcy albo w innym typie projektu, użytkownik dostałby taki model.

**Marcówki są „stabilne”, bo podstawowe progi rzutu powstały na nich.** Okno grubości pasm (0,45–1,9) pochodzi
z pierwszej wersji analizatora. Przy ±20 % Marcówki zmieniają się w jednym kierunku na cztery. Lucerna nie
przechodzi w żadnym, Jabłonki zmieniają się w każdym, a dach Bakop w trzech **[pomiar]**. Takie zachowanie
pokazuje stała ustawiona pod jeden typ rysunku. Inne domy leżą na krawędzi jej zakresu. Wartości z jednego domu
podano wtedy, zanim powstał zestaw porównawczy.

**Ramy szczytowej szuka się tylko tam, gdzie miały ją Marcówki.** Gałąź z `reconstruct-v2.ts:2806` obsługuje tylko
szczyt od frontu i od tyłu. Dom z identyczną ramą na szczycie bocznym nie dostanie jej nigdy **[kod]**. Z kolei
każdy dom ze szczytem od frontu dostanie ją, jeśli pod krawędzią dachu jest 0,25–1,5 m jasnego tonu. Jasny tynk
szczytu pod ciemną dachówką może dawać taki pas, więc możliwe są fałszywe ramy **[kod]**. W zestawie
rozwojowym nie ma drugiego domu ze szczytem od frontu. Taki szczyt ma jeden dom kontrolny (Piórkówki) i ramy
nie dostał **[pomiar]**. Nie sprawdzono, czy ma ją na elewacji. Rama, opaska i portal to cechy rozpoznawcze Marcówek z CLAUDE.md.
Analizator czyta je dobrze właśnie tam.

**Reguły z EXTERIOR-COMPLETE działają tylko na Bakopy.** Tło z drzew i tolerancja garażu zmieniają wynik wyłącznie
tego domu **[pomiar]**. To niekoniecznie błąd: drzewa za dachem i garaż z tabeli pomieszczeń zdarzają się w innych
projektach. Na 9 domach nie ma jednak żadnego drugiego przypadku, który by te reguły potwierdzał. Dach złożony
Bakop (etap R) zmienia się przy 5 z 46 perturbacji (L2, L4, L10, L11, B1). To najsłabiej ugruntowany element
zestawu.

**Część stałych nie robi nic.** Przedziały powierzchni w wyborze odczytu, `CHAIN_REACH_M` (Zefiranty),
`GATE_BAY_*` (garaż Bakop), konwencje grubości ścian i przedziały okapu nie zmieniły żadnego domu przy ±20–30 %
**[pomiar]**. Nie ma dowodu, że są dostrojone. Nie wiadomo też, czy w ogóle czemuś służą na tych domach.

## 5. Pełna tabela perturbacji [pomiar]

Skróty: `=` model bez zmian (ten sam skrót), **ODMOWA** oznacza brak modelu, `pow.` to powierzchnia zabudowy w m², `kond.` kondygnacje, `dach` rodzaje
dachów (G dwuspadowy, F płaski, `+Np` liczba połaci), `otwory` rodziny: W okno, D drzwi, GD drzwi przeszklone,
MP przeszklenie wielodzielne, G brama. `≈` znaczy, że zmienił się skrót modelu, ale nie zmieniła się żadna
śledzona wielkość, np. zmieniły się wysokości otworów albo nazwy pomieszczeń.

| wariant | domów ze zmianą | Marc. | Bak. | Luc. | Ruk. | Werb. | Jabł. | Klem. | Narc. | Zef. |
|---|---|---|---|---|---|---|---|---|---|---|
| B1-trees-off | 2 | = | dach +5p→F1/G1 | = | = | = | = | = | = | ≈ |
| C1-chimney-stack-0.25 | 1 | = | = | = | komin 1→0 | = | = | = | = | = |
| C2-chimney-render-off | 1 | ≈ | = | = | = | = | = | = | = | = |
| C3-chimney-render-0.3 | 0 | = | = | = | = | = | = | = | = | = |
| D1-panes-0.16 | 0 | = | = | = | = | = | = | = | = | = |
| D2-panes-0.26 | 0 | = | = | = | = | = | = | = | = | = |
| E1-eavesopen-0.9 | 0 | = | = | = | = | = | = | = | = | = |
| E2-eavesopen-1.5 | 0 | = | = | = | = | = | = | = | = | = |
| F1-no-footprint | 3 | = | = | pow. 95→8; dach G1→—; komin 2→0; okn.dach 1→0; brama 1→0; otwory G1→0,GD2→0,MP1→0,W8→4 | pow. 108→58; dach F2+4p→F3; komin 1→0; okn.dach 5→0; brama 1→0; otwory D3→1,G1→0,MP1→0,W11→8 | = | pow. 104→94; kond. 2→1; komin 1→0; brama 1→0; otwory G1→0,MP3→2,W10→6 | = | = | = |
| F2-no-page-figures | 9 | ≈ | ≈ | pow. 95→8; dach G1→—; komin 2→0; okn.dach 1→0; brama 1→0; otwory G1→0,GD2→0,MP1→0,W8→4 | pow. 108→58; dach F2+4p→F3; komin 1→0; okn.dach 5→0; brama 1→0; otwory D3→1,G1→0,MP1→0,W11→8 | dach F1+4p→F1; komin 1→0; okn.dach 3→0; otwory D0→2 | pow. 104→94; kond. 2→1; komin 1→0; brama 1→0; otwory G1→0,MP3→2,W10→6 | ≈ | ≈ | ≈ |
| F3-no-room-table | 9 | ≈ | ≈ | ≈ | ≈ | ≈ | ≈ | ≈ | ≈ | ≈ |
| F4-no-garage-area | 0 | = | = | = | = | = | = | = | = | = |
| F5-no-height | 3 | = | = | dach G1→—; komin 2→0; okn.dach 1→0; otwory W8→9 | dach F2+4p→F2; komin 1→0; okn.dach 5→0; otwory W11→12 | dach F1+4p→F1; komin 1→0; okn.dach 3→0; otwory D0→2 | = | = | = | = |
| G1-garage-tol-0.07 | 1 | = | brama 1→3; otwory G1→3,MP2→0 | = | = | = | = | = | = | = |
| G2-gatebay-depth-3.6 | 0 | = | = | = | = | = | = | = | = | = |
| G3-gatebay-depth-5.4 | 0 | = | = | = | = | = | = | = | = | = |
| G4-lining-0.7 | 0 | = | = | = | = | = | = | = | = | = |
| L1-wallwin-min-0.35 | 7 | pow. 131→137; dach F1/G1→F2/G1; otwory D0→1,MP5→6,W3→4 | ≈ | **ODMOWA** | pow. 108→109; kond. 2→1; dach F2+4p→F2; komin 1→0; okn.dach 5→0; otwory D3→1,W11→7 | ≈ | pow. 104→94; brama 1→0; otwory G1→0,MP3→2,W10→11 | = | = | komin 2→0; okn.dach 4→3 |
| L2-wallwin-min-0.55 | 7 | = | dach +5p→F2/G1; otwory D1→3,GD2→0 | **ODMOWA** | ≈ | ≈ | pow. 104→94; brama 1→0; otwory G1→0,MP3→2,W10→11 | ≈ | = | otwory W12→13 |
| L3-wallwin-max-1.5 | 9 | ≈ | moduły | **ODMOWA** | pow. 108→110; komin 1→0; otwory D3→1 | pow. 115→117; komin 1→2; brama 1→0; otwory G1→0,W11→12 | pow. 104→94; brama 1→0; otwory G1→0,MP3→2,W10→11 | pow. 79→88; kond. 2→1; dach —→F3; otwory GD2→0,MP0→1,W11→7 | kond. 2→1; komin 2→0; otwory W6→3 | komin 2→0; okn.dach 4→2 |
| L4-wallwin-max-2.3 | 5 | = | dach +5p→F2/G1; otwory D1→3,GD2→0 | **ODMOWA** | komin 1→2; otwory W11→9 | = | pow. 104→94; brama 1→0; otwory G1→0,MP3→2,W10→11 | ≈ | = | = |
| L5-storeyshare-0.6 | 1 | = | = | = | ≈ | = | = | = | = | = |
| L6-storeyshare-0.9 | 0 | = | = | = | = | = | = | = | = | = |
| L7-conventionwall-0.30 | 0 | = | = | = | = | = | = | = | = | = |
| L8-conventionwall-0.46 | 0 | = | = | = | = | = | = | = | = | = |
| L9-massfrac-0.28 | 0 | = | = | = | = | = | = | = | = | = |
| L10-massfrac-0.42 | 2 | = | dach +5p→F2/G1; otwory D1→3,GD2→0 | kond. 2→1; dach G1→—; komin 2→0; okn.dach 1→0; otwory GD2→1,W8→5 | = | = | = | = | = | = |
| L11-mincell-0.35 | 4 | ≈ | dach +5p→F2/G1; otwory D1→3,GD2→0 | = | ściany 55→58 | = | = | = | pow. 85→85 | = |
| L12-mincell-0.55 | 3 | = | = | = | = | = | = | ≈ | ≈ | otwory MP2→1,W12→13 |
| L13-plausiblewall-0.55 | 0 | = | = | = | = | = | = | = | = | = |
| O1-vehicle-2.6 | 3 | = | = | brama 1→0; otwory G1→0,W8→9 | = | brama 1→0; otwory G1→0,MP1→2 | brama 1→0; otwory G1→0,W10→11 | = | = | = |
| O2-vehicle-1.8 | 0 | = | = | = | = | = | = | = | = | = |
| O3-doormax-1.1 | 0 | = | = | = | = | = | = | = | = | = |
| O4-doormax-1.5 | 3 | = | = | = | = | otwory D0→1,W11→10 | = | otwory D0→2,GD2→0 | = | otwory GD1→0,W12→13 |
| O5-multipanel-1.6 | 1 | = | = | otwory GD2→1,MP1→2 | = | = | = | = | = | = |
| O6-multipanel-2.4 | 2 | otwory GD2→4,MP5→3 | = | = | = | = | otwory GD0→1,MP3→2 | = | = | = |
| O7-head-2.0 | 9 | ≈ | ≈ | ≈ | ≈ | ≈ | ≈ | otwory GD2→3,W11→10 | ≈ | ≈ |
| O8-head-2.4 | 9 | ≈ | ≈ | ≈ | ≈ | ≈ | ≈ | ≈ | ≈ | ≈ |
| R1-resolver-tight | 0 | = | = | = | = | = | = | = | = | = |
| R2-resolver-loose | 0 | = | = | = | = | = | = | = | = | = |
| T1-chainreach-0.7 | 0 | = | = | = | = | = | = | = | = | = |
| T2-chainreach-1.3 | 0 | = | = | = | = | = | = | = | = | = |
| W1-frag-off | 2 | = | = | **ODMOWA** | **ODMOWA** | = | = | = | = | = |
| W2-frag-accept-5pc | 1 | = | = | = | **ODMOWA** | = | = | = | = | = |
| W3-storey-off | 1 | = | = | = | = | = | pow. 104→94; kond. 2→1; komin 1→0; brama 1→0; otwory G1→0,MP3→2,W10→6 | = | = | = |

Warianty: `F*` usuwają liczby ze strony (`footprint_area`, wszystkie liczby i tabela pomieszczeń, sama tabela,
`garage_area`, `building_height`). `W*` dotyczą odczytów ratunkowych w `fragmented-walls.ts` (wyłączenie, próg
±5 %, wyłączenie odczytu piętra). `R*` to przedziały 0,06/0,2 w `plan-resolution.ts:404` i `layout-gate.ts:162-163`
(±25 %). `O*` to progi z `opening-reading.ts`. `C*` dotyczą kominów (`roof-details.ts:537,557`). `B1` wyłącza
`elevationBackground`. `G*` to `GARAGE_BODY_AREA_TOLERANCE` i `GATE_BAY_*`. `T*` to `CHAIN_REACH_M`. `L*` obejmuje
`layout.ts` (okno pasm, udział ścian w kondygnacji, konwencja grubości ściany, udział ścian w bryle) oraz
`plan-decomposition.ts` (najmniejsza komórka) i `plan-resolution.ts` (wiarygodna grubość ściany). `E*` to
`EAVES_OPEN_MIN_M`. `D*` to `minPaneShare` z L1. Wartość po zmianie jest w nazwie wariantu.

## 6. Modułowość: co ścieżka lokalna naprawdę buduje

Odpowiedź na pytanie OWNER-a: czy analizator nadal składa dom z modułowych okien, drzwi, dachów i ścian, łącznie
z dachami na różnych poziomach i lukarnami. Dane z dziewięciu biegów stanu wyjściowego **[pomiar]**. Pokrycie
kodu sprawdzono biegiem Marcówek z `NODE_V8_COVERAGE` **[pomiar]**, a ścieżki API z kodu **[kod]**.

| Moduł / rodzaj | Ścieżka lokalna (telefon) | Tylko API / wzorzec | Dowód |
|---|---|---|---|
| Okna (`WINDOW_FIXED`, `WINDOW_SASH`) | **tak**, 9/9 domów | – | moduły w każdym modelu stanu wyjściowego. Typ nadają głównie reguły dostawy (`assignJoineryModules`, `geometry/src/delivery-rules.ts:36`). Podział szyb odczytany przez L1 (`SET_MODULE`) tylko w 4/9 domów. |
| Drzwi zewnętrzne, balkonowe, przesuwne, wewnętrzne (`ENTRANCE_DOOR`, `BALCONY_DOOR`, `SLIDING_HS`, `INTERIOR_DOOR`) | **tak** | – | jw. `SLIDING_HS` tylko Marcówki i Bakopy |
| Brama garażowa (`GARAGE_DOOR` + `GARAGE_SECTIONAL`) | **tak**, 6/9 (Marcówki, Bakopy, Lucerna, Rukola, Werbena, Jabłonki) | – | `opening-reading.ts:323-345`, segmenty bramy z L1 |
| Ściany jako elementy (oś, grubość, złącza) | **tak** | operacje modułowe H8 (`ADD_WALL`, `UPDATE_WALL`…) tylko przez API/odczyt rzutu H8 | `model.walls`, `wallJunctions`; `consult/correct/walls.ts` ma 0 wywołań w biegu Marcówek |
| Dach dwuspadowy / płaski (`Roof` GABLE/FLAT) | **tak** | – | Marcówki, Lucerna, Jabłonki, Narcyzy, Rukola, Werbena |
| Dach z połaci (kopertowy, kosze, dach złożony) | **tak** | – | połacie: Bakopy 5 (złożony, etap R), Zefiranty 4 (kopertowy), Rukola 4, Werbena 4 |
| Dachy na różnych poziomach (bryła główna + niższa przybudówka) | **tak** | – | Marcówki: dwuspadowy 40° + płaski nad garażem; Rukola, Werbena: płaskie + połacie. Rukola i Werbena mają w rzeczywistości dachy spadziste, a nie płaskie (V11). |
| Moduł konstrukcji dachu (`Roof.assembly`, moduł zestawu połaci) | **tak** (reguła dostawy `assignRoofAssemblies`) | – | 8/9 domów; Klematisy bez dachu |
| Lukarny `GABLE` / `SHED` / `FLAT` | **nie** | **tylko API** (`roofFeatures`, `ADD_DORMER`) | `run.ts:136-138,653`; L1 nazywa lukarny bez budowania (`local-describer.ts:314-316`); `roof-feature.ts` ma 0 wywołań |
| „Jaskółka” (lukarna ścienna, front w licu elewacji) | **nie** | **tylko API** (lukarna z frontem `FLUSH`) | jw.; w wysłanych scenach Lucerny, Rukoli, Werbeny i Jabłonek pochodzi z API |
| Lukarna łukowa („wole oko”, eyebrow) | **nie** | **nigdzie** | brak typu w `model/src/schema.ts:1153` i `dormer.ts` |
| Kominy | **tak**, 7/9 domów | dopisanie przez API (`ADD_CHIMNEY`) | `roof-details.ts:529`; L1: Bakopy 0 zamiast 2 |
| Okna dachowe (`Rooflight` + moduł `ROOFLIGHT`) | **tak**, 6/9 | `ADD_ROOF_WINDOW` przez API | `roof-details.ts`, `reconstruct-v2.ts:2770-2795` |
| Rama szczytowa (`GABLE_FRAME`) | **tylko przy szczycie od frontu** (w tym zestawie tylko Marcówki) | `ADD_GABLE_FRAME` przez API | `reconstruct-v2.ts:2806` |
| Balkony, tarasy | **tak** | – | Marcówki 2+2, Lucerna 1+0, Rukola 0+4, Klematisy 1+5 |
| Pergola, ekran z listew | pergola z rysunku słupów (`v2/pergola.ts`); ekran **nie** | `ADD_PERGOLA`, `ADD_SLAT_SCREEN` przez API | L1: Bakopy 0 z 2 pergol lokalnie |

**„Jaskółka”.** W tym repozytorium tak nazywana jest lukarna ścienna, której front przedłuża elewację
(`scenes.ts:1020`, `describe/dormers.ts:5`). Model zna lukarny `GABLE`, `SHED`, `FLAT` (i `UNKNOWN`)
(`model/src/schema.ts:1152-1153`, `model/src/dormer.ts`). Nie ma typu łukowego „wole oko” (eyebrow). Ścieżka
lokalna nie buduje **żadnej** lukarny. Czytnik L1 (`describe/dormers.ts`) tylko je nazywa, ze statusem
`TRACE_UNCERTAIN` i `executed: false` (`local-describer.ts:314-316`). `applyRoofFeatures`
(`reconstruct-v2.ts:3424`) dostaje lukarny wyłącznie z pętli konsultacji API (`run.ts:136-138,653`). W biegu
Marcówek `roof-feature.ts`, `plane-roof.ts`, `described-house.ts`, `house/*` i `consult/massing/*` mają 0 wywołanych
funkcji. Lukarny we wszystkich wysłanych scenach pochodzą z API.

## 7. Co to znaczy dla domów w ogóle

- **Zgodność powierzchni nie jest miarą jakości tego zestawu.** U 3 z 9 domów została spełniona z definicji, bo
  liczba z katalogu dopuściła wynik. Każde porównanie „błąd powierzchni względem katalogu” trzeba odtąd
  podawać osobno dla domów, w których katalog wybierał odczyt, i dla pozostałych.
- **Ścieżka lokalna dobrze działa na domach podobnych do Marcówek.** Takie domy mają rzut ok. 850 px z wyraźnymi
  ścianami, piętro albo poddasze z wysokościami w przekroju, szczyt od frontu i kominy na obu rzutach. Im dalej
  od tego wzoru (ściany przerywane znakiem wodnym, poddasze bez kalenicy w przekroju, dachy kopertowe z lukarnami),
  tym bardziej wynik zależy od liczb ze strony i od reguł dopisanych dla jednego domu.
- **Domy spoza zestawu.** Na 6 losowo wybranych nowych domach ARCHON analizator zbudował model w 2 przypadkach,
  a odmówił w 4. Jeden z dwóch modeli ma skalę wziętą z liczby z katalogu (część 1, „Kontrola”). Wynik 9/9 na
  domach rozwojowych opisuje dopasowanie do nich, a nie skuteczność na ofercie wydawcy.
- **Ostatnia ślepa próba odbyła się 16.10.2026.** To data ostatniego z 13 wpisów w `holdout/LEDGER.ndjson`. Wszystkie późniejsze reguły (EXTERIOR-COMPLETE, v3.5x, L1, V11) oceniano na
  domach, na których je pisano. Raport V11 mówi to wprost: „Zbiór wykorzystany do doboru reguł nie byłby
  wiarygodnym sprawdzianem”.
- **Brak blokady liczb dla nowszych domów.** Testy architektury zakazują liczb Marcówek i Rarytasów, ale nie Bakop,
  Zefirantów ani domów L1/V11. Dziś żadna ich liczba nie jest w kodzie **[kod]**, ale nic tego nie pilnuje.

## 8. Proponowana kolejność napraw

1. **Odczyty ratunkowe (poz. 1): zamienić katalog z sędziego w pytanie.** Odczyt ratunkowy niech przechodzi
   bramki z samego rysunku: dwie osie, pokrycie ścian, zgodna grubość, łańcuch wymiarowy. Liczba z katalogu niech
   tylko zgłasza niezgodność jako pytanie do użytkownika („rzut daje 95 m², strona podaje 97,9 m² — zgadza się?”)
   i niech nie wybiera spośród odczytów. Liczbę użytą do wyboru oznaczyć jako zużytą (jak w `published-scale.ts`),
   żeby `coverage: MATCHES` nie udawało potwierdzenia. Sprawdzian: F1 (bez powierzchni) nie może dawać 8 m²
   ani 58 m² ze statusem „kompletny”. Ma dać odmowę albo pytanie.
2. **Okno pasm ścian (poz. 2) i udział ścian (poz. 4): wyprowadzić z rysunku.** Zamiast stałych 0,45/1,9 i 0,35
   wziąć rozkład grubości pasm danego arkusza: dwa skupienia, ściana zewnętrzna i działowa, a próg w dolinie między
   nimi. Akceptacja: wynik stabilny przy ±20 % w każdym domu, nie tylko w Marcówkach.
3. **Rama szczytowa (poz. 3): uogólnić albo usunąć.** Gałąź symetryczna dla kalenicy X i test pasa na kontrast
   z tynkiem szczytu, a nie tylko „jasny ton”. Do tego czasu ramę oznaczać `TRACE_UNCERTAIN` i pytać użytkownika.
4. **Progi otworów (poz. 5): oprzeć bramę na symbolu, nie na szerokości.** Prowadnice, napis „garaż” i panel na
   elewacji już istnieją. Szerokość 2,2 m niech będzie tylko dolną granicą sensowności (np. 1,8 m). Gdy
   szerokość wypada między 2,0 a 2,6 m bez symbolu, zadać pytanie.
5. **Reguły jednego domu (poz. 6): zostawić, ale znaleźć drugi przypadek.** Tło z drzew i garaż z tabeli są
   sensowne fizycznie. Brakuje im drugiego domu, który by je potwierdzał. Dodać do zestawu dwa domy z drzewami
   za dachem i z garażem w osobnej bryle, a jeśli reguła nic tam nie zmienia albo psuje, uprościć ją.
6. **Dach bez kalenicy w przekroju (poz. 7): pytać o wysokość, zamiast cicho rezygnować z dachu.** Brak
   `building_height` daje dziś dom bez dachu. Lepsze jest pytanie albo `DISPLAY_ASSUMPTION` z kątem ze strony.
7. **Zamrozić reguły i wrócić do ślepej próby.** Wylosować z `holdout/pool.txt` nowe domy (w tym etapie wybrano
   6 do kontroli, zob. część 1, „Kontrola”) i nie poprawiać kodu na nich. Blokadę liczb z testów architektury rozszerzyć
   na Bakopy, Zefiranty i domy L1/V11.
8. Stałe bez efektu (koniec tabeli w części 4) można zostawić. Usuwać je dopiero wtedy, gdy któryś z nowych domów
   pokaże, że szkodzą.

## 9. Czego nie sprawdzono

- **Progi przed odczytem wymiarów nie były perturbowane**: bramki OCR (`MIN_SCORE`, pewność odczytu cyfr), wybór
  kopii rzutu, wielkość arkusza (`reading-size.ts`), skala z łańcuchów wymiarowych. Powtórka używa zapisanych
  odczytów, więc każda taka zmiana wymagałaby pełnego biegu (3–8 min na dom).
- Wysokości otworów i parapety nie są w tabeli porównań (`≈`). Perturbacje wysokości nadproża (O7/O8) zmieniły
  je we wszystkich domach, ale nie mierzono, w którą stronę od rysunku.
- Nie sprawdzano poprawności modeli względem rysunków (pozycje ścian, otworów, kominów). Audyt mierzy tylko
  wrażliwość i proweniencję. Liczby z katalogu to jedyne „prawdy” w tabelach.
- Nie sprawdzano ścieżki API (konsultacja, arbitraż brył, `roofFeatures`) ani starszego czytnika H8.
- Nie uruchamiano niczego na telefonie. Ścieżkę telefonu odtworzono na Linuksie x64 w Node 24 z tymi samymi
  modelami ONNX, a nie z pakietu z APK.
- Dowód „pod który dom” opiera się na komunikatach commitów i raportach etapów. 422 z 635 stałych wprowadzono
  w commitach, które nie nazywają żadnego domu. Tam pochodzenie pozostaje nieznane.
- Nie użyto `research/source-to-model/l1/run-all.sh`. Ten sam przebieg (`runAnalysis` jak w `local.ts`,
  te same kopie bajtów, `localDescribe: ON`) wykonuje `research/a1-overfit/ablate-run.ts`, z dodanym zrzutem
  i powtórką.

## 10. Jak odtworzyć

```bash
SP=<katalog tymczasowy poza repozytorium z kopiami bajtów z houses.tsv>
# czysta kopia HEAD z własnymi dowiązaniami @buildapp (skrypt mktree.sh w SP/a1), potem dla każdego domu:
node_modules/.bin/vite-node research/a1-overfit/ablate-run.ts -- --mode dump   --url <adres> --cache $SP/<cache> --house <dom> --out $SP/a1/out/dump/<dom>
node_modules/.bin/vite-node research/a1-overfit/ablate-run.ts -- --mode replay --url <adres> --cache $SP/<cache> --house <dom> --in $SP/a1/out/dump/<dom> --out $SP/a1/out/<wariant>/<dom> [--strip-facts footprint_area|ALL] [--strip-rooms]
# dom kontrolny (pobranie przez sieć do katalogu tymczasowego):
node_modules/.bin/vite-node research/a1-overfit/ablate-run.ts -- --mode dump --online --url <adres> --cache $SP/a1/controls/<dom>/cache --house <dom> --out $SP/a1/out/dump/<dom>
```

Wariant kodu to kopia drzewa z jedną podmianą tekstu. Lista podmian jest w tabeli w części 5. Zrzuty, kopie bajtów,
skróty modeli i podsumowania zostają w katalogu tymczasowym. Rysunki i strony wydawcy nie są w repozytorium.
