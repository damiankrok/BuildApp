# B3 · Lokalny analizator i APK 1398

Wersja solvera `2.48.0`, kod aplikacji `010b0644`. Punktem odniesienia jest `7ee57f55` z raportem po B1 i B2. Analiza działa lokalnie. Odczyt projektu z linku nadal wymaga pobrania publicznej strony i rysunków, jeśli nie ma ich w pamięci podręcznej. Nie używano zewnętrznego konsultanta ani płatnego API.

## Co pozostało po B1 i B2

1. Lukarny nie przechodziły od opisu do modelu. Linia okapu wynikająca z wysokości ścian potrafiła wypadać około metra powyżej linii na rysunku. Zbyt wysoki pas dachu pomijał dolną część lukarny.
2. Przy niższym skrzydle na tle wysokiej ściany nie wystarczało szukanie krawędzi na tle nieba. Brakowało dachu pulpitowego, część dachów zastępowała płaska płyta.
3. Brak potwierdzenia pionu na wszystkich kondygnacjach usuwał kominy. Jedna próbka koloru zmieniała wszystkie ściany. Wspólna krawędź przy garażu zasłaniała wejście.
4. Bez powierzchni z katalogu bywał wybierany fragment rzutu. Niektóre domy nie miały dachu. Przy piwnicy powierzchnia płyty odbiegała od zewnętrznego obrysu ścian.
5. Nadal wymagają pracy skala i grubość ścian na słabych rzutach, drzwi oznaczone samym łukiem, niejednoznaczne strony boczne, obróbka wymiarów i koszt OCR.

## Co zmieniło się w modelu

- **Lukarny i jaskółki.** Czytnik porównuje zarejestrowane linie dachu z faktycznym pasem między okapem i kalenicą na danej elewacji. Przenosi proporcje na odpowiednią połać. Uwzględnia przeszklenie, wspólny parapet oraz kształt szczytu. Polecenie `ADD_DORMER` tworzy ściany, otwór w dachu, połacie i okno, jeśli szkło dało się rozpoznać. Przegrody poddasza kończą się przed frontem lukarny. Moduł „wole oko” (`EYEBROW`) ma łuk przybliżony dwunastoma segmentami. Sprawdzono go na syntetycznej geometrii. W 15 jawnych projektach zbudowane lukarny były dwuspadowe.
- **Niższe dachy.** Dla przyległej, niższej bryły analizator porównuje linię poziomą, pojedynczy spadek w obie strony i dwa spadki. Osobno szuka dwóch skośnych krawędzi nad okapem na końcu kopertowym. Uwzględnia drugą elewację i niezależnie podany kąt, jeśli są dostępne. Wysoka krawędź jednej połaci przylega do wyższej ściany. Słaby odczyt pozostawia wcześniejszy wariant, w tym przybliżony płaski dach.
- **Kominy.** Odczyt pionowych krawędzi i czapy wymaga potwierdzenia w kolejnym widoku. Powtarzające się obserwacje trafiają do jednego modułu. Przybliżoną pozycję i przekrój sprawdza jeszcze wykonawca `ADD_CHIMNEY`.
- **Elewacje i drzwi.** Odcień może być różny na każdej stronie bryły. Przy skrzydle zasłaniającym wejście czytnik sprawdza ościeża i sąsiednie przekroje rzutu. Potrzebuje również otworu sięgającego podłogi na elewacji. Domniemane parametry drzwi mają oznaczenie `ASSUMED`. Ta reguła dotyczy osłoniętego wejścia na parterze.
- **Rzut i kalenica.** Zasięg fragmentów ścian i filarów jest weryfikowany na tym samym arkuszu. Gdy nie ma powierzchni zabudowy, niepełny wariant czeka na sprawdzenie pełniejszego. Przy braku odczytu kalenicy alternatywna oś wymaga potwierdzenia wysokością, kątem i ścianką kolankową. Odtworzone w ten sposób wysokości są szacunkowe.
- **Uruchamianie i pomiar.** Dwa lokalne procesy OCR zapisują osobne pliki robocze. Skrypt pomiarowy pokazuje obok historycznej powierzchni płyty również przybliżoną sumę pól prostokątów brył parteru bez podwójnego liczenia części wspólnych. W testach Androida po H1 wejście do dodawania domu prowadzi przez przełącznik domów.

## Porównanie 9 projektów deweloperskich i 6 z grupy inspect

Pełny odczyt lokalny przygotował dane OCR i metryki dla 15 projektów. Przy porównywaniu rekonstrukcji obie wersje dostały identyczne pakiety, graf i metryki. Skróty pakietów zgadzają się dla wszystkich 15 par. Powtórki obejmowały rekonstrukcję, opis i weryfikację. Maksymalnie dwa projekty były analizowane równocześnie, z włączonym opisem lokalnym. Wynik pomiaru mówi, co zbudowano. Trafność każdego elementu wymaga oddzielnej oceny.

| Miara | Dev przed | Dev po | Jawne przed | Jawne po |
|---|---:|---:|---:|---:|
| Gotowe modele | 9 | 9 | 6 | 6 |
| Domy z dachem, w tym przybliżonym | 8 | 9 | 6 | 6 |
| Lukarny | 0 | 6 | 0 | 3 |
| Kominy | 12 | 16 | 5 | 12 |
| Okna dachowe | 19 | 20 | 15 | 15 |
| Otwory zewnętrzne | 131 | 133 | 109 | 113 |
| Otwory ze statusem założenia całego elementu | 15 | 12 | 32 | 33 |
| Otwory bez modułu | 0 | 0 | 2 | 2 |
| Drzwi wewnętrzne | 83 | 83 | 67 | 67 |
| Powierzchnia płyty w granicach ±6% od katalogu | 6 | 6 | 3 | 3 |

Dla żadnego z 15 projektów nie zmniejszyła się liczba otworów zewnętrznych, kominów, okien dachowych ani drzwi wewnętrznych. Powierzchnia płyty pozostała taka sama. **Marcówki mają identyczny plik modelu bajt po bajcie.** Wzrost liczby otworów przyjętych w grupie jawnej wynika z jawnie oznaczonego przybliżenia wejścia w Kalateach. Licznik historyczny sprawdza status całego obiektu. Pojedyncze parametry mogą być oznaczone jako założenia także przy statusie pochodzącym ze źródła.

| Dom | Wynik i ograniczenia |
|---|---|
| Robinie | 2 lukarny i 3 kominy, poprzednio po 0. Pozostał niższy płaski dach z założenia. |
| Dziewanna | Wróciły 2 kominy, powstała lukarna i niższy dach pulpitowy z kątem około 24°. Płyta nad piwnicą ma ok. 100,36 m², zewnętrzny obrys brył ok. 123,81 m², katalog 126,84 m². Wynik płyty nadal wynosi ok. −21%, a odchylenie obrysu brył ok. −2,4%. To różne miary. |
| Kalatee | Zamiast szerokiego przeszklenia model ma we wnęce drzwi o szacowanej szerokości 1,20 m. Liczba kominów wzrosła z 1 do 2. Bryła z otworami piętra nad garażem nadal utrudnia odtworzenie niższego dachu kopertowego. Nie usunięto okien, by wymusić inny dach. |
| Jałowce | Osobny jasny front i ciemne skrzydło garażu. Rozpoznane drzwi obok skrzydła mają szacowaną szerokość 1,11 m. |
| Klematisy | Dach dwuspadowy, 2 lukarny, komin i okno dachowe. Nadal 13 otworów zewnętrznych. Na poddaszu jeden wcześniejszy tylny otwór drzwiowy zastąpiło okno lukarny. Poprawność rozróżnienia drzwi balkonowych od okien wymaga kontroli. |
| Lucerna i Rukola | Po usunięciu z pakietu wyłącznie faktu o powierzchni zabudowy otrzymano ok. 95,16 i 108,41 m² zamiast ok. 8 i 58 m² z B1. Dla każdej pary z tą informacją i bez niej pliki modeli B3 są identyczne. |
| Diaski i Kalatee | Powierzchnie pozostają zaniżone o ok. 20% i 16%. W Diaskach wciąż są 2 otwory bez modułu. |

Obejrzano wizualizacje geometrii przed i po dla Robinii, Dziewanny, Klematisów, Jałowców, Kalatei i Marcówek. Wizualizator pomija teren i upraszcza materiały. Na przykład w Dziewannie odsłania piwnicę. Weryfikacja na telefonie pozostaje otwarta.

## Pomiar końcowy na 12 projektach

Próbę stanowi 6 projektów jawnych i 6 zapieczętowanych. Tych ostatnich nie oglądano ani nie używano do dostrajania. Po zamrożeniu kodu przeprowadzono na nich pełną analizę offline z lokalnym OCR przez `l1/local-run.ts`, z ustawieniami `JOBS=2` i `DESCRIBE=ON`. Zebrano tylko wyniki zbiorcze. Punkt odniesienia pochodzi z [pomiaru B1 i B2](POMIAR_B1_B2_HOLDOUT.md).

| Miara | B1 + B2 | B3 | B3, tylko 6 zapieczętowanych |
|---|---:|---:|---:|
| Gotowe modele | 12/12 | 12/12 | 6/6 |
| Powierzchnia płyty w granicach ±6% od katalogu | 6/12 | 6/12 | 3/6 |
| Przybliżony obrys brył w granicach ±6% od katalogu | brak pomiaru | 8/12 | 4/6 |
| Lukarny w modelach | 0 | 4 | 1 |
| Otwory ze statusem założenia | 62/195 (31,8%) | 63/200 (31,5%) | 30/87 (34,5%) |

W zapieczętowanej szóstce powstało łącznie 9 kominów, 10 okien dachowych i 67 drzwi wewnętrznych. Dwa otwory nie dostały modułu. Mediana czasu pełnego przebiegu wyniosła ok. 509 s na współdzielonej maszynie. Na tej samej szóstce poprzednio 30 z 86 otworów było przyjętych. Wspomniane w B2 20 z 52 dotyczyło tylko trzech projektów obsłużonych już w A2.

**Wniosek.** Przybyło detali dachu również poza próbą jawną. Odsetek przyjętych otworów zmienił się minimalnie, a historyczna miara powierzchni pozostała bez zmian. Dodatkowy pomiar brył nie jest podstawą do ogłoszenia poprawy z 6 do 8 domów. Brak ręcznej oceny zapieczętowanych projektów wyklucza wniosek o poprawnym położeniu każdego elementu.

## Koszt i dalsze ryzyko

- Podczas przygotowania 15 wejść mediana ekstrakcji metryk wyniosła ok. 301 s. To łącznie przetwarzanie rysunków, odczyt i inne operacje, zatem nie można przypisać całego kosztu OCR.
- W powtórkach ze wspólnymi metrykami mediana czasu samej rekonstrukcji na tym środowisku wyniosła odpowiednio ok. 26 s i 60 s. Łączny czas CPU procesów powtórek wzrósł z ok. 504 do 686 s. Obciążenie maszyny różniło się, równolegle działały testy i w części przebiegu Gradle. Wynik wskazuje ryzyko wzrostu kosztu i wymaga oddzielnego pomiaru obu wersji na tym samym urządzeniu. Nie stwierdzono przyspieszenia.
- Następny pomiar powinien rozdzielić odczyt wymiarów, ponowne próby dopasowania brył i weryfikację modułów. Pozostają także nierozstrzygnięte strony symetrycznych elewacji, skala słabych rzutów i drzwi bez widocznej przerwy w ścianie. Nie trenowano nowej sieci i nie modyfikowano wag OCR.

## Weryfikacja i APK

- `npx tsc --noEmit -p tsconfig.json` zakończono bez błędów.
- Przeszło 3470 z 3470 testów w 307 plikach. Polecenie `npx vitest run packages/reconstruction packages/model packages/analysis-service packages/source-metrics packages/geometry apps/local-analyzer` wykonano z opcjami `--maxWorkers=1 --no-isolate --testTimeout=300000 --hookTimeout=300000` i lokalnym środowiskiem Node 18 do sprawdzenia pakietu telefonu.
- Kontrola dodanych linii 20 plików w `packages/*/src` skanerem z `tests/architecture/generalization.test.ts` dla 15 jawnych pakietów obejmowała 15 identyfikatorów, 25 słów projektu i 156 zapisów liczb. Brak trafień. Dodatkowe wyszukanie nazw z list projektów również niczego nie wykryło. To kontrola zmian, nie dowód braku dopasowania do próby.
- Android z włączonym analizatorem lokalnym, zadania `:app:testDebugUnitTest`, `:app:lintDebug`, `previewApks` i `:app:compileDebugAndroidTestKotlin`. Przeszło 721 testów, 3 pominięto. Lint zgłosił 0 błędów i 13 ostrzeżeń. Zastosowano kompilację offline z lokalnym SDK i zweryfikowanymi plikami modeli oraz bibliotekami Node. Pominięto zadania ponownego pobierania tych samych plików.
- APK `com.buildplan.preview`, kod `1398`, wersja `0.1398.0-owner`. Sprawdzono podpisy czterech wariantów. W ARM64 potwierdzono obecność modułu analizatora, biblioteki Node, modelu OCR, słownika i klasyfikatora rysunków. SHA-256 ARM64 wynosi `70ec1484ca1648beebd11e1eed78e9749069e2e76cdc82b109de99140b3fe268`.
- Testy urządzeniowe skompilowano. Brak dostępnego `emulator-5570` uniemożliwił ich uruchomienie. Nie potwierdzono zachowania UI, płynności ani czasu analizy na S25 Ultra.
