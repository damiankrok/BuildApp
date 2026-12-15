# A1 • Czy lokalny analizator jest „dostrojony pod Marcówki”?

15 grudnia 2026 · gałąź `a1-overfit-audit` od `main` 90a4fbae · etap wyłącznie diagnostyczny: zachowanie analizatora
nie zostało zmienione. W repozytorium przybył tylko ten raport i skrypt badawczy `research/a1-overfit/ablate-run.ts`
(sam odczyt i powtórka, bez zapisu do repozytorium, bez płatnych wywołań).

## Najkrótsza odpowiedź

1. **Nie ma twardego kodowania Marcówek w kodzie, który działa na telefonie.** Kod nie zawiera nazwy, adresu, numeru
   projektu, oczekiwanej powierzchni ani wymiaru Marcówek. Nie wczytuje też modelu wzorcowego. Pilnują tego testy
   architektury. Szczegóły w części 2.
2. **Marcówki przechodzą z innych powodów.** Na nich zbudowano pierwsze wersje analizatora (wrzesień 2026). Wiele
   ogólnych reguł ma kształt właśnie tego domu: szczyt od frontu z ramą, kominy murowane na obu kondygnacjach, garaż
   w bryle głównej, arkusze ARCHON w rozmiarze ok. 850 px. Marcówki to **jedyny** z dziewięciu domów, na którym w
   powtórce nie zmieniło się nic po usunięciu liczb ze strony katalogu. To **jedyny** dom z dachem dwuspadowym
   ustawionym kalenicą prostopadle do frontu i **jedyny**, w którym analizator w ogóle szuka ramy szczytowej.
3. **To, co aplikacja pokazuje jako „Dom w marcówkach”, nie jest dzisiejszym wynikiem analizatora.** Jest to
   zamrożony wynik z listopada (analizator plus odczyty API i szkice OWNER-a), poprawiony ręcznym audytem 1:1
   i obserwacjami wpisanymi przez asystenta. Szczegóły w części 3.
4. **Trzy z dziewięciu domów „przechodzą” tylko dzięki liczbie z katalogu.** Lucerna, Rukola i Jabłonki wychodzą
   poprawnie tylko dlatego, że wynik zgadza się z powierzchnią zabudowy podaną na stronie. Bez tej liczby Lucerna
   ma 8 m² zamiast 95, Rukola 58 zamiast 108, a Jabłonki tracą piętro. Zgodność powierzchni nie świadczy więc
   o poprawności tych domów. Ta sama liczba dopuszcza wynik i potem go „potwierdza”.
5. **Najbardziej dostrojone elementy** to w kolejności: ratunkowe odczyty z 14.12 (pod Lucernę, Rukolę
   i Jabłonki), rama szczytowa (pod Marcówki), progi otworów i bram, reguły EXTERIOR-COMPLETE (pod Bakopy
   i Zefiranty), okna w podziale szyb z etapu L1. Ranking z dowodami jest w części 4.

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
- **Perturbacje.** Do sprawdzenia wybrano 46 wariantów. Każdy wariant to kopia drzewa z jedną zmianą. Zwykle
  wartość przesunięto o ±20–30 % albo wyłączono całą gałąź. Osobno usuwano liczby ze strony katalogu: powierzchnię
  zabudowy, wysokość, powierzchnię garażu i tabelę pomieszczeń. W każdym domu mierzono to samo: czy powstał model,
  powierzchnię zabudowy względem katalogu, liczbę kondygnacji, dachy, otwory według rodzin, bramy, kominy, okna
  dachowe, ramy szczytowe i moduły stolarki.
- **Historia.** Dla 635 nazwanych stałych liczbowych z `reconstruction`, `source-metrics`, `source-analyzer`,
  `source-cv` i `analysis-service` ustalono commit, który je wprowadził (`git log -S`). Sprawdzono też, czy commit
  i raport etapu wskazują konkretny dom.

### Stan wyjściowy (HEAD 90a4fbae, ścieżka telefonu, te same bajty) [pomiar]

Moduły to typy stolarki, które dobrał etap L1 i reguły dostawy.

BASELINE_TABLE

Różnice względem `AUDYT_ANALIZATORA_V11.md`: tam Klematisy, Narcyzy i Zefiranty nie były w tabeli. Tu mają odpowiednio
−12,7 %, −6,9 % i −6,2 % powierzchni. Klematisy nadal nie mają dachu.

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
z dwiema warstwami ręcznych poprawek. Dzisiejszy lokalny bieg na Marcówkach daje model zgodny z nią co do bryły.
Etap L1 sprawdził, że różnią się tylko wykończenia (`stage-reports/artifacts/v3650/STAGE_L1.md:33`), ale skróty
są inne. Pozostałe pięć scen (Bakopy, Lucerna, Rukola, Werbena, Jabłonki) to biegi przez **API** z nagranymi
odpowiedziami czytnika (H5/H7), a nie wyniki ścieżki lokalnej.

**Czy wynik analizatora jest gdzieś porównywany z wzorcem, zastępowany nim albo do niego poprawiany?** W kodzie
wykonawczym nie. `chooseDelivered` (`analysis-service/src/consult/choose.ts:26`, wołane w `run.ts:658`), arbitraż
brył (`consult/body-arbitration.ts`) i `roofFeatures` (`run.ts:653`) działają tylko, gdy wywołuje je pętla
konsultacji API. `local.ts` nie podaje żadnej z tych opcji. Wzorzec Marcówek czytają tylko testy wzorca
(`tests/benchmark/structural.test.ts`) na zamrożonych kandydatach. Analizator nie ma do niego dostępu.

## 4. Ranking elementów najbardziej dostrojonych

Kategorie: **(a)** pod jeden dom, **(b)** pod zestaw domów rozwojowych albo pod jednego wydawcę, **(c)** ogólna
reguła z uzasadnieniem fizycznym. „Zmienione domy” to liczba domów z 9, w których perturbacja zmieniła wynik.

RANKING_TABLE

### Co oznaczają najważniejsze pozycje

FINDINGS_TEXT

## 5. Pełna tabela perturbacji [pomiar]

Skróty: `=` model bez zmian (ten sam skrót), `≈` zmienił się tylko opis albo nazwy (bryła, otwory, dach i kominy bez
zmian), **ODMOWA** oznacza brak modelu, `pow.` to powierzchnia zabudowy w m², `kond.` kondygnacje, `dach` rodzaje
dachów (G dwuspadowy, F płaski, `+Np` liczba połaci), `otwory` rodziny: W okno, D drzwi, GD drzwi przeszklone,
MP przeszklenie wielodzielne, G brama.

ABLATION_TABLE

## 6. Modułowość: co ścieżka lokalna naprawdę buduje

Odpowiedź na pytanie OWNER-a: czy analizator nadal składa dom z modułowych okien, drzwi, dachów i ścian, łącznie
z dachami na różnych poziomach i lukarnami. Dane z dziewięciu biegów stanu wyjściowego **[pomiar]**. Pokrycie
kodu sprawdzono biegiem Marcówek z `NODE_V8_COVERAGE` **[pomiar]**, a ścieżki API z kodu **[kod]**.

MODULARITY_TABLE

**„Jaskółka”.** W tym repozytorium tak nazywana jest lukarna ścienna, której front przedłuża elewację
(`scenes.ts:1020`, `describe/dormers.ts:5`). Model zna lukarny `GABLE`, `SHED`, `FLAT` (i `UNKNOWN`)
(`model/src/schema.ts:1152-1153`, `model/src/dormer.ts`). Nie ma typu łukowego „wole oko” (eyebrow). Ścieżka
lokalna nie buduje **żadnej** lukarny. Czytnik L1 (`describe/dormers.ts`) tylko je nazywa, ze statusem
`TRACE_UNCERTAIN` i `executed: false` (`local-describer.ts:314-316`). `applyRoofFeatures`
(`reconstruct-v2.ts:3424`) dostaje lukarny wyłącznie z pętli konsultacji API (`run.ts:136-138,653`). W biegu
Marcówek `roof-feature.ts`, `plane-roof.ts`, `described-house.ts`, `house/*` i `consult/massing/*` mają 0 wywołanych
funkcji. Lukarny we wszystkich wysłanych scenach pochodzą z API.

## 7. Co to znaczy dla domów w ogóle

GENERAL_TEXT

## 8. Proponowana kolejność napraw

FIX_ORDER

## 9. Czego nie sprawdzono

NOT_CHECKED

## 10. Jak odtworzyć

```bash
SP=<katalog tymczasowy poza repozytorium z kopiami bajtów z houses.tsv>
# czysta kopia HEAD z własnymi dowiązaniami @buildapp (skrypt mktree.sh w SP/a1), potem dla każdego domu:
node_modules/.bin/vite-node research/a1-overfit/ablate-run.ts -- --mode dump   --url <adres> --cache $SP/<cache> --house <dom> --out $SP/a1/out/dump/<dom>
node_modules/.bin/vite-node research/a1-overfit/ablate-run.ts -- --mode replay --url <adres> --cache $SP/<cache> --house <dom> --in $SP/a1/out/dump/<dom> --out $SP/a1/out/<wariant>/<dom> [--strip-facts footprint_area|ALL] [--strip-rooms]
```

Wariant kodu to kopia drzewa z jedną podmianą tekstu. Lista podmian jest w tabeli w części 5. Zrzuty, kopie bajtów,
skróty modeli i podsumowania zostają w katalogu tymczasowym. Rysunki i strony wydawcy nie są w repozytorium.
