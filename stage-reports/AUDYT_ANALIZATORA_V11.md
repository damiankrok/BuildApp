# BuildApp v11 • dom z linku na telefonie

14 grudnia 2026 · gałąź `codex/statystyki-przekroj` · stan początkowy `681a63cd`

**Wynik testu rekonstrukcji** — wcześniej powstawały 4 modele na 6 prób, teraz 6 na 6. To sześć znanych przykładów z zestawu L1, na których diagnozowano błędy. Wyniku nie można przenosić na całą ofertę ARCHON. Każdy model zawiera elementy wymagające sprawdzenia.

**Zakres** — w testowym APK v10 dla `com.buildplan.preview.visualglass` wyłączono silnik opcją `-PlocalAnalyzer=false`. Sam ekran analizy i kod OCR w repozytorium nie wystarczały do uruchomienia lokalnego odczytu. Wariant ARM64 v11 zawiera środowisko nodejs-mobile 18.20.4, modele i WebAssembly. Domyślnie wybiera analizę na telefonie, jeżeli lokalny silnik jest dostępny. Tryb usługi pozostaje opcjonalny. W analizie lokalnej telefon łączy się z serwisem projektu i serwerami jego materiałów. Nie wymaga konta w usłudze AI ani klucza Claude.

## Wyniki na tych samych rysunkach

Wartości w m² oznaczają powierzchnię zabudowy parteru. Błąd to różnica względem liczby z katalogu, podzielona przez tę liczbę. Wartości przed zatrzymaniem to odrzucone próby, których użytkownik nie otrzymywał jako gotowych domów.

| Projekt | Przed | Po | Katalog | Błąd | Co trzeba sprawdzić |
|---|---:|---:|---:|---:|---|
| [Dom w lucernie ver. 3](https://www.archon.pl/projekty-domow/projekt-dom-w-lucernie-ver-3-m176211e82a669) | stop przy 8,25 | 95,16 | 97,92 | −2,82% | Skala tylko z jednej osi, lukarna, ściany przy schodach i kuchni |
| [Dom w rukoli 4](https://www.archon.pl/projekty-domow/projekt-dom-w-rukoli-4-m52d7f2491c6af) | stop przy 58,18 | 108,41 | 114,51 | −5,33% | Wykusz, błędnie płaskie fragmenty dachu z przodu i podział pomieszczeń |
| [Dom w jabłonkach 24 G](https://www.archon.pl/projekty-domow/projekt-dom-w-jablonkach-24-g-m53e28ec04b3e0) | 94,04, bez poddasza | 104,49 | 104,81 | −0,31% | Odsunięte wejście, szerokość bramy, lukarna i liczba kominów |
| [Dom w marcówkach GE](https://www.archon.pl/projekty-domow/projekt-dom-w-marcowkach-ge-m2fa281446a8ca) | 130,71 | 130,71 | 131,16 | −0,35% | Okna szczytowe i wysokości otworów. Dwa kominy i trzy okna połaciowe w modelu |
| [Dom w bakopach G2E](https://www.archon.pl/projekty-domow/projekt-dom-w-bakopach-g2e-mbb9288266b05e) | 226,54 | 226,54 | 227,89 | −0,59% | Brak kominów widocznych na elewacjach, połączenie dachów |
| [Dom w werbenach 4](https://www.archon.pl/projekty-domow/projekt-dom-w-werbenach-4-m47fe17e58215b) | 115,31 | 115,31 | 115,08 | +0,20% | Pomimo zbliżonej powierzchni skala nie ma niezależnego potwierdzenia. Brakuje lukarny z balkonem, wejście odczytano jako okno, dach garażu jest płaski |

Dla Lucerny i Werben wynik zachowuje `UNVERIFIED` i ograniczenie użycia wymiarów. Zgodność powierzchni nie rozstrzyga o położeniu każdej ściany. Liczbę z katalogu wykorzystano do odrzucania sprzeczności. Nowe procedury nie przeskalowują bryły do oczekiwanej powierzchni.

## Co już było w repozytorium

- [Umowa analizatora](../docs/ANALYZER_CONTRACT.md) określa rolę źródeł, niepewność i sprawdzanie wyniku. [ADR-L1](../docs/ADR-L1-LOCAL-DESCRIBER.md) opisuje lokalny odczyt. [Raport L1](artifacts/v3650/STAGE_L1.md) zawiera starsze pomiary. [ADR-H8](../docs/ADR-H8-NUMERIC-PLAN-READ-AND-MODULAR-WALLS.md) opisuje numeryczny odczyt rzutów i korekty modułowych ścian.
- [Uruchomienie na telefonie](../apps/local-analyzer/src/local.ts) przekazuje adres do [wspólnego silnika](../packages/analysis-service/src/run.ts). Adapter odnajduje rzuty, elewacje i przekroje. MobileNetV4 small pomaga sklasyfikować materiał. PP-OCRv6 tiny rozpoznaje wycięte napisy liczbowe. Oba modele są dołączone do aplikacji. Żaden z nich samodzielnie nie buduje domu 3D z fotografii perspektywicznej.
- Rozpoznana liczba musi trafić na właściwą linię wymiarową. Z grubości i przebiegu ścian powstają obrysy. Dopasowanie kondygnacji, przekrojów i elewacji ustala pozostałe wymiary. [Rekonstrukcja](../packages/reconstruction/src/v2/reconstruct-v2.ts) tworzy elementy parametryczne, potem silnik buduje i ponownie odtwarza model oraz sprawdza jego geometrię.
- **Ściany** mają oś, grubość i kondygnację. Mechanizm korekty H8 obsługuje m.in. `ADD_WALL`, `UPDATE_WALL`, `REMOVE_WALL` i `ADD_DOOR`. Końce ścian łączą się z innymi ścianami, a drzwi wymagają otworu w konkretnej ścianie. H8 obejmuje osobny format opisu rzutu. Lokalna ścieżka nie ma kompletnego odpowiednika czytnika H8 z dawnej usługi.
- **Drzwi, bramy i okna** powstają z przerw w ścianach. [Czytnik](../packages/reconstruction/src/v2/openings-v2.ts) szuka m.in. symbolu skrzydła, łuku otwierania, przeszklenia, prowadnic bramy i wymiarów w kółku. [Klasyfikator](../packages/reconstruction/src/v2/opening-reading.ts) uwzględnia poziom parapetu, garaż w wykazie pomieszczeń i wygląd elewacji. [Moduł L1](../packages/analysis-service/src/describe/local-describer.ts) może wykonać `SET_MODULE` po odczytaniu podziałów szyb lub segmentów bramy. Sam katalog części nie gwarantuje wykrycia brakującego otworu.
- **Kominy i okna połaciowe** wymagają powiązania wskazań z rzutu, obrazów i połaci dachu. Odpowiada za to [czytnik detali dachu](../packages/reconstruction/src/v2/roof-details.ts). Bez ustalenia płaszczyzny dachu i zgodnego położenia kolejny klasyfikator zdjęć nie rozwiąże problemu lokalizacji.

### Dlaczego poprawny metraż nadal może dać zły wygląd

Na frontowej elewacji Werben widać skośny dach nad garażem i lukarnę z balkonem nad wejściem. Model ma prostą bryłę z płaskim zamknięciem garażu oraz okno w miejscu drzwi. W Rukoli front z łamanym dachem rozpadł się na dwie dobudowane bryły ze zbyt wysokimi ścianami i płaskim dachem. W obu przypadkach analizator nie powiązał spadków z konkretnymi fragmentami budynku. Dla trzech takich części wybrał zastępcze zamknięcie `ASSUMED_FOR_RENDERING`. Wpływa to również na położenie otworów i kominów.

W [mechanizmie lukarn](../packages/reconstruction/src/v2/roof-feature.ts) gotowe są trzy rodzaje modułów. Ich budowa wymaga określenia połaci, pozycji i parametrów. [Wejście lokalne](../apps/local-analyzer/src/local.ts) nie przekazuje pełnego zestawu korekt `roofFeatures` dostępnych przy analizie wspomaganej. Współrzędne trzeba jeszcze ustalić ze zgodnych rzutów i elewacji. Samo rozpoznanie słowa „lukarna” lub obecności lukarny na wizualizacji nie określa jej położenia.

## Trzy iteracje

1. **Pobieranie i odczyt kopii.** Maksymalnie trzy równoległe pobrania zasobów. Kolejność odpowiedzi nie zmienia kolejności danych. Ponowne użycie zdekodowanych rysunków w etapie pomiarowym. [Wybór kopii](../packages/source-metrics/src/plan-copies.ts) porównuje rysunki tego samego piętra, proporcje obrazu, ilość i rozmieszczenie ciemnych linii. Mniejszy rzut z wymiarami pozostaje w grafie źródeł. Jego pomiar jest pomijany dopiero po potwierdzeniu skali większego rysunku przez co najmniej trzy punkty odniesienia. Inne piętra i tabele powierzchni pozostają osobne. Zapis decyzji w śladzie to `PLAN_COPY`.
2. **Skala i ciągłość ścian.** [Ponowny odczyt](../packages/reconstruction/src/v2/fragmented-walls.ts) rozdziela ciemne odcinki ścian od jasnych znaków wodnych. Zachowuje oryginalny obraz przy odczycie drzwi i okien. W Lucernie odczyt szablonowy dał 410, a model OCR 910. Dwie różne linie pokazały 910 cm na 528 px oraz 860 cm na 499 px. Obie wskazują około 1,72 cm/px. W przypadku sporu dwóch możliwych skal algorytm rezygnuje z tej korekty. W Rukoli zachowano oryginalną skalę. Ponowna próba wymaga m.in. zgodności grubości, pokrycia ścian i kontroli powierzchni. W Jabłonkach pierwotna skala dopasowania poddasza 0,608 była niejednoznaczna. Oba rzuty mają pasujące pasma ścian, po 477 × 370 px. Ponowne dopasowanie dało 1,000. Program sprawdza obie osie, grubość, jednoznaczność i podparcie piętra.
3. **Stolarka i obsługa.** Decyzja o bramie na jednej elewacji nie oznacza już, że wszystkie ściany tej bryły należą do garażu. W Lucernie tylna brama zmieniła się w przeszklenie 2,70 m. Gdy jedna prowadnica jest częściowo zasłonięta, wymagany jest dodatkowo przerywany odcinek spinający obie prowadnice. W Jabłonkach otwór z przodu został rozpoznany jako brama. Zmierzona szerokość przerwy ok. 2,51 m różni się od 2,75 m na rysunku. Do weryfikacji pozostaje przypisanie opisu w kółku i odczyt cofniętych drzwi. Ekran dodawania domu pokazuje tryb przed wysłaniem linku. „Wklej” czyta schowek dopiero na żądanie i akceptuje jeden adres HTTPS, także w tekście z tytułem projektu.

Nie trenowano modelu na sześciu domach. Błędy powstawały również po poprawnym rozpoznaniu cyfr. Zbiór wykorzystany do doboru reguł nie byłby wiarygodnym sprawdzianem nowych wag.

## Jak odtworzyć wynik

Pierwsze sześć pozycji z [listy L1](../research/source-to-model/l1/houses.tsv) pobrano z publicznych stron projektów. Zachowano lokalnie oryginały oraz obserwacje i odczyty OCR. Początkowa analiza obejmowała klasyfikację obrazów, pełny odczyt wymiarów i lokalny moduł L1. Do porównania rekonstrukcji przed zmianą i po niej wykorzystano dokładnie te same dane wejściowe. W [pliku pomiarów](artifacts/audyt-v11/pomiary.json) są skróty źródeł, obserwacji, pomiarów i modeli. Oryginały wydawcy pozostają poza repozytorium.

Przykład dla Lucerny po instalacji zależności i przygotowaniu lokalnych modeli OCR i klasyfikacji obrazów. Pierwsze polecenie odczytuje link z listy testowej. Pobranie wymaga sieci. Dwie kolejne analizy korzystają z lokalnych plików. Powtórzenie po zmianie strony wydawcy może dać inne skróty.

```bash
url=$(awk -F '\t' '$1=="lucernie" {print $2}' research/source-to-model/l1/houses.tsv)
out=.cache/audyt-v11/lucernie
node_modules/.bin/vite-node packages/source-package/scripts/acquire.ts -- "$url" --cache "$out/cache" --out "$out/package.json"
node_modules/.bin/vite-node research/source-to-model/l1/local-run.ts -- --url "$url" --cache "$out/cache" --house lucernie --describe ON --sheets ALL --out "$out/all"
node_modules/.bin/vite-node research/source-to-model/l1/local-run.ts -- --url "$url" --cache "$out/cache" --house lucernie --describe ON --out "$out/phone"
```

Porównaj pliki `audit.json`, `model.json` i `trace.json`. Opcja `--sheets ALL` wyłącza pomijanie mniejszych kopii. Nadal używa poprawionej rekonstrukcji. Do odtworzenia stanu sprzed poprawek służy punkt wyjścia podany w nagłówku.

## Pomiar obciążenia

W osobnym teście [program uruchamiany przez telefon](../apps/local-analyzer/scripts/run-host.mjs) pobrał projekt Lucerny bez pamięci podręcznej, zbudował bryłę oraz scenę i posprzątał katalog roboczy. Uruchomiono go na komputerze z Linux x64 i Node 24, przed ostatnimi korektami odczytu bramy i piętra. Plik modelu jest identyczny bajt po bajcie z wynikiem końcowej rekonstrukcji na zapisanych obserwacjach.

- Całość zajęła 799,6 s. Środowisko miało dwa wirtualne rdzenie i jednocześnie wykonywało inne zadania. Szczytowe zużycie pamięci procesu wyniosło około 944 MiB. Brakuje pomiarów na fizycznym Androidzie.
- Pobranie strony i materiałów zajęło około 43 s. Etap `METRIC_FRAMES` zajął 683,8 s. W jego obrębie 33 partie OCR poświęciły 34,0 s na ładowanie oraz 210,9 s na odczyt i obsługę partii. Tych czasów nie należy dodawać drugi raz do całego przebiegu.
- Raport `recogniser.crops` liczy 296 etykiet wymiarowych z rozpoznaniem zewnętrznym względem czytnika szablonowego. Obydwa czytniki pracują lokalnie. Proces OCR otrzymał łącznie 651 wycinków, w tym ponowne odczyty, oznaczenia otworów i wysokości. Narzędzie L1 raportuje teraz oba liczniki osobno.

### Wpływ odraczania kopii rzutów

Porównanie pełnego odczytu wszystkich rysunków z ponownym uruchomieniem OCR w ustawieniach telefonu, na tych samych plikach. Liczby dotyczą etykiet wymiarowych. Odsetek pominiętych etykiet nie mówi, o ile skróci się cała analiza.

| Dom | Wszystkie kopie | Ustawienia telefonu | Mniej etykiet | Identyczny skrót modelu |
|---|---:|---:|---:|---|
| Bakopy | 253 | 177 | 30,0% | tak |
| Rukola | 229 | 182 | 20,5% | tak |
| Jabłonki | 273 | 212 | 22,3% | tak |
| Marcówki | 300 | 268 | 10,7% | tak |
| **Razem** | **1055** | **839** | **20,5%** | **4 z 4** |

Powtórne analizy Jabłonek i Marcówek uruchomiono po ostatnich zmianach, łącznie z ponownym odczytem rysunków z pamięci podręcznej. Zajęły odpowiednio 597,4 i 600,2 s przy równoległym obciążeniu. Bakopy i Rukolę testowano również podczas prac, przed ostatnimi korektami odczytu piętra i prowadnic. W każdej z czterech prób skrót modelu odpowiada końcowej rekonstrukcji z pełnego zestawu pomiarów.

W Lucernie i Werbenach skala dużego rzutu nie spełniała warunków pominięcia miniatur. Test na syntetycznym planie dodatkowo sprawdza, że w razie braku potwierdzenia skali oba rysunki przechodzą cały odczyt.

## Kontrola wersji na telefon

- Sprawdzenie typów `npm run typecheck` powiodło się. W końcowym przebiegu Vitest przeszło 418 testów w 29 plikach. Zakres obejmował pobieranie, rysunki zapasowe, odczyt, klasyfikację otworów, geometrię i lokalny silnik. Włączono testy zgodności z Node 18.20.4. Wcześniejszy przebieg powtórzono po wyłączeniu wstrzykiwania proxy do symulacji Node bez ICU oraz po skończeniu zmian w odczycie piętra.
- Dodatkowo odczytano silnik i wagi wprost ze zbudowanego APK. Uruchomiono jego `main.mjs --self-test ocr` na Linux x64 z Node 18.20.4 i symulacją braku ICU. Uzyskano `MATCH` dla wzorca i 92 dokładne odpowiedzi na 96 syntetycznych etykiet. To sprawdza powtarzalność czytnika. Nie mierzy skuteczności rekonstrukcji domu.
- 82 testy JVM w sześciu zestawach dotyczących linków, kontraktu, stanu analizy, plików silnika oraz testu OCR. Wszystkie przeszły.
- Kompilacja Androida ARM64 zakończona powodzeniem. Sprawdzono podpis przez `apksigner`, wyrównanie ZIP i skróty SHA-256 wszystkich 12 plików z manifestu analizatora. Pakiet zawiera obie sieci ONNX, biblioteki natywne i środowisko WebAssembly.
- APK testowe `com.buildplan.preview.visualglass`, `versionCode=11`, `0.11.0-owner`, ma ten sam certyfikat co v10. Wersja do testów prywatnych. Przy kompilacji odtworzenie tego podpisu wymaga tego samego klucza.

```bash
cd apps/android
./gradlew -PvisualReview=glass -PpreviewVersionCode=11 -PlocalAnalyzer=true -Pandroid.injected.build.abi=arm64-v8a :app:assembleDebug :app:testDebugUnitTest --tests '*AnalyzerClientTest' --tests '*LocalAnalysisTest' --tests '*LocalRuntimeFilesTest' --tests '*AnalyzerContractTest' --tests '*OcrSelfTestTest' --tests '*AnalysisTrackerTest'
```

Nie uruchamiano APK na Galaxy S25 Ultra. Biblioteki ARM64 `libnode.so` i `libbuildapp_node_bridge.so` mają wyrównanie segmentów ELF 4 KiB. Zgodność z urządzeniami wymagającymi wyłącznie stron 16 KiB wymaga osobnego sprawdzenia i przebudowy tych bibliotek. Testy komputerowe nie mierzą uruchomienia JNI, dostępu do serwisu z telefonu, zużycia baterii ani zakończenia procesu przez Androida przy braku pamięci.

### Próba na urządzeniu

1. Zainstaluj jako aktualizację v10, zachowując dane. Przy konflikcie podpisu przerwij instalację.
2. Wybierz „Dodaj dom z linku”. Sprawdź, czy widzisz „Analiza na tym telefonie”. Wbudowany test odczytu powinien potwierdzić zgodność 96 etykiet.
3. Zacznij od adresu Lucerny z tabeli. Wybierz „Wklej” i „Analizuj projekt”. Do pobrania materiałów potrzebny jest internet. Sprawdź obrót domu, widok parteru, poddasze, bramę z przodu i przeszklenie od ogrodu.
4. Powtórz na Jabłonkach. Porównaj poddasze, bramę i drzwi wejściowe z oryginałem. Osobno sprawdź anulowanie, ponowny start i otwarcie zapisanego domu. Przy awarii zachowaj kod i etap z diagnostyki.

## Priorytety kolejnej iteracji

1. **Dopasowanie opisu do otworu.** Powiązać szerokość i wysokość w kółku z parą ościeży na rzucie i elewacją. Rozróżnić szerokość nominalną bramy od światła otworu. Dla wejścia we wnęce śledzić krótszą ścianę za linią fasady.
2. **Dach i kominy.** Porównać rzut górnej kondygnacji z co najmniej dwiema elewacjami. Przy sprzecznych odczytach pokazać użytkownikowi miejsce wymagające zatwierdzenia przed dodaniem modułu.
3. **Czas i pamięć.** Na telefonie zebrać czas poszczególnych rzutów, ilość pamięci i temperaturę po kolejnych przebiegach. Porównać grupowanie małych partii odczytów i zwalnianie dużych obrazów po ostatnim użyciu. Sprawdzać zgodność modelu i anulowanie po każdej optymalizacji.
4. **Ocena niezależna.** Zamrozić reguły i przygotować oddzielne domy z ręcznym oznaczeniem ścian, bram, drzwi, kominów i okien. Liczyć pominięcia, fałszywe trafienia i odchylenia położenia. Dopiero na tej podstawie wybierać dodatkowe wagi lub uczyć klasyfikator.
